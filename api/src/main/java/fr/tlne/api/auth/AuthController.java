package fr.tlne.api.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Connexion du propriétaire : état de session, installation du premier compte, connexion.
 * La déconnexion est gérée par Spring Security (POST /api/auth/logout, voir SecurityConfig).
 *
 * <p>Codes : 401 identifiants ou jeton faux, 403 jeton CSRF absent ou périmé, 409 installation fermée,
 * 429 trop d'essais, 503 serveur occupé. Aucun corps d'erreur.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    /** Identifiant : lettres, chiffres, point, tiret, tiret bas. */
    static final String USERNAME_PATTERN = "^[A-Za-z0-9._-]{3,40}$";

    public record SessionState(boolean authenticated, String username, boolean setupAvailable) {}

    public record SetupRequest(
        @NotNull @Size(max = 200) String token,
        @NotNull @Pattern(regexp = USERNAME_PATTERN) String username,
        @NotNull @Size(max = 200) String password) {

        @AssertTrue
        public boolean isPasswordAcceptable() {
            return PasswordPolicy.isAcceptable(password);
        }
    }

    public record LoginRequest(
        @NotNull @Size(max = 40) String username,
        @NotNull @Size(max = 200) String password) {}

    private final SetupService setup;
    private final OwnerSignIn signIn;
    private final LoginThrottle throttle;
    private final KnownDevices knownDevices;

    public AuthController(SetupService setup, OwnerSignIn signIn, LoginThrottle throttle, KnownDevices knownDevices) {
        this.setup = setup;
        this.signIn = signIn;
        this.throttle = throttle;
        this.knownDevices = knownDevices;
    }

    /**
     * État de connexion. Seul point qui émet le cookie XSRF-TOKEN (le front le renvoie
     * en en-tête X-XSRF-TOKEN sur chaque écriture).
     */
    @GetMapping("/session")
    public SessionState session(@AuthenticationPrincipal OwnerPrincipal owner, CsrfToken csrfToken) {
        csrfToken.getToken();
        if (owner != null) return new SessionState(true, owner.getUsername(), false);
        return new SessionState(false, null, setup.isAvailable());
    }

    @PostMapping("/setup")
    public ResponseEntity<SessionState> setup(
            @Valid @RequestBody SetupRequest body, HttpServletRequest request, HttpServletResponse response) {
        // Installation fermée : réponse immédiate, sans consommer d'essai.
        if (!setup.isAvailable()) return ResponseEntity.status(HttpStatus.CONFLICT).build();

        LoginThrottle.Attempt attempt = throttle.tryAcquire(ClientIp.of(request), false);
        if (attempt == null) return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();

        return switch (setup.createFirstOwner(body.token(), body.username(), body.password())) {
            case BAD_TOKEN -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            case CLOSED -> {
                throttle.release(attempt);
                yield ResponseEntity.status(HttpStatus.CONFLICT).build();
            }
            case CREATED -> {
                throttle.release(attempt);
                yield signedIn(signIn.signIn(body.username(), body.password(), request, response));
            }
        };
    }

    @PostMapping("/login")
    public ResponseEntity<SessionState> login(
            @Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        LoginThrottle.Attempt attempt = throttle.tryAcquire(ClientIp.of(request), knownDevices.isKnown(request));
        if (attempt == null) return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();

        // Un mot de passe trop long pour BCrypt ne peut pas être le bon : refus sans calcul.
        OwnerPrincipal owner = PasswordPolicy.fitsHash(body.password())
            ? signIn.signIn(body.username(), body.password(), request, response)
            : null;
        if (owner == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        throttle.release(attempt);
        return signedIn(owner);
    }

    @ExceptionHandler(HashingGate.BusyException.class)
    public ResponseEntity<Void> busy() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).header("Retry-After", "5").build();
    }

    private static ResponseEntity<SessionState> signedIn(OwnerPrincipal owner) {
        if (owner == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return ResponseEntity.ok(new SessionState(true, owner.getUsername(), false));
    }
}
