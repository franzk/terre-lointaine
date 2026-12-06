package fr.tlne.api.auth;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Appareils sur lesquels le propriétaire s'est déjà connecté (voir LoginThrottle).
 * Cookie TL_DEVICE aléatoire (256 bits), HttpOnly, limité à /api/auth ; seule son empreinte est en base.
 * Le cookie ne donne AUCUN accès : il évite seulement le plafond global d'essais.
 */
@Service
public class KnownDevices {

    static final String COOKIE = "TL_DEVICE";
    static final Duration LIFETIME = Duration.ofDays(400);

    private final JdbcTemplate jdbc;
    private final boolean secureCookie;
    private final SecureRandom random = new SecureRandom();

    public KnownDevices(JdbcTemplate jdbc, @Value("${server.servlet.session.cookie.secure:true}") boolean secureCookie) {
        this.jdbc = jdbc;
        this.secureCookie = secureCookie;
    }

    public boolean isKnown(HttpServletRequest request) {
        String token = readCookie(request);
        if (token == null) return false;
        Integer found = jdbc.queryForObject(
            "SELECT count(*) FROM known_device WHERE token_hash = ? AND created_at > now() - make_interval(days => ?)",
            Integer.class, hash(token), (int) LIFETIME.toDays());
        return found != null && found > 0;
    }

    /** Après une connexion réussie : renouvelle ou crée le cookie de l'appareil. */
    public void remember(UUID ownerId, HttpServletRequest request, HttpServletResponse response) {
        String previous = readCookie(request);
        if (previous != null) {
            jdbc.update("DELETE FROM known_device WHERE token_hash = ?", (Object) hash(previous));
        }
        byte[] raw = new byte[32];
        random.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        jdbc.update("INSERT INTO known_device (token_hash, owner_id) VALUES (?, ?)", hash(token), ownerId);
        // Ménage : appareils expirés.
        jdbc.update("DELETE FROM known_device WHERE created_at < now() - make_interval(days => ?)",
            (int) LIFETIME.toDays());
        response.addHeader("Set-Cookie", ResponseCookie.from(COOKIE, token)
            .httpOnly(true)
            .secure(secureCookie)
            .sameSite("Strict")
            .path("/api/auth")
            .maxAge(LIFETIME)
            .build()
            .toString());
    }

    private static String readCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie cookie : cookies) {
            if (COOKIE.equals(cookie.getName()) && cookie.getValue() != null && cookie.getValue().length() == 43) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private static byte[] hash(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
