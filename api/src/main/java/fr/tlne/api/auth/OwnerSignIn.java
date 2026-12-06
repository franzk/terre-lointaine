package fr.tlne.api.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Service;

/**
 * Ouvre la session du propriétaire après vérification du mot de passe :
 * nouvel identifiant de session (fixation), nouveau jeton CSRF, contexte enregistré en base,
 * appareil mémorisé.
 */
@Service
public class OwnerSignIn {

    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository contextRepository;
    private final CsrfAuthenticationStrategy csrfStrategy;
    private final HashingGate hashingGate;
    private final KnownDevices knownDevices;
    private final SecurityContextHolderStrategy holder = SecurityContextHolder.getContextHolderStrategy();

    public OwnerSignIn(
            AuthenticationManager authenticationManager,
            SecurityContextRepository contextRepository,
            CsrfTokenRepository csrfTokenRepository,
            HashingGate hashingGate,
            KnownDevices knownDevices) {
        this.authenticationManager = authenticationManager;
        this.contextRepository = contextRepository;
        this.csrfStrategy = new CsrfAuthenticationStrategy(csrfTokenRepository);
        this.hashingGate = hashingGate;
        this.knownDevices = knownDevices;
    }

    /**
     * Vérifie le mot de passe et ouvre la session.
     *
     * @return le propriétaire connecté, ou null si l'identifiant ou le mot de passe est faux
     * @throws HashingGate.BusyException si trop de vérifications sont déjà en cours
     */
    public OwnerPrincipal signIn(String username, String password, HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication;
        try {
            authentication = hashingGate.run(() -> authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(username, password)));
        } catch (AuthenticationException e) {
            return null;
        }

        request.getSession();
        request.changeSessionId();
        csrfStrategy.onAuthentication(authentication, request, response);

        SecurityContext context = holder.createEmptyContext();
        context.setAuthentication(authentication);
        holder.setContext(context);
        contextRepository.saveContext(context, request, response);

        OwnerPrincipal owner = (OwnerPrincipal) authentication.getPrincipal();
        knownDevices.remember(owner.id(), request, response);
        return owner;
    }
}
