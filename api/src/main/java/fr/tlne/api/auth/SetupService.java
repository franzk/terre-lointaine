package fr.tlne.api.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Création du premier compte propriétaire.
 *
 * <p>Ouverte seulement si un jeton d'installation est configuré (TL_SETUP_TOKEN, 24 caractères minimum)
 * ET qu'aucun compte n'existe. Une fois le compte créé, elle est définitivement fermée,
 * même si le jeton reste configuré. L'univers initial (tl.initial-universe) est créé en même temps.
 */
@Service
public class SetupService {

    static final int MIN_TOKEN_LENGTH = 24;
    private static final Logger log = LoggerFactory.getLogger(SetupService.class);

    private final OwnerRepository owners;
    private final PasswordEncoder passwordEncoder;
    private final HashingGate hashingGate;
    private final JdbcTemplate jdbc;
    private final byte[] setupToken;
    private final String initialUniverseId;
    private final String initialUniverseTitle;

    public SetupService(
            OwnerRepository owners,
            PasswordEncoder passwordEncoder,
            HashingGate hashingGate,
            JdbcTemplate jdbc,
            @Value("${tl.setup-token:}") String setupToken,
            @Value("${tl.initial-universe.id}") String initialUniverseId,
            @Value("${tl.initial-universe.title}") String initialUniverseTitle) {
        this.owners = owners;
        this.passwordEncoder = passwordEncoder;
        this.hashingGate = hashingGate;
        this.jdbc = jdbc;
        String token = setupToken == null ? "" : setupToken.strip();
        if (!token.isEmpty() && token.length() < MIN_TOKEN_LENGTH) {
            log.warn("TL_SETUP_TOKEN ignoré : {} caractères minimum", MIN_TOKEN_LENGTH);
            token = "";
        }
        this.setupToken = token.getBytes(StandardCharsets.UTF_8);
        this.initialUniverseId = initialUniverseId;
        this.initialUniverseTitle = initialUniverseTitle;
    }

    public enum Outcome { CREATED, BAD_TOKEN, CLOSED }

    @Transactional(readOnly = true)
    public boolean isAvailable() {
        return setupToken.length > 0 && owners.count() == 0;
    }

    /** Vrai si le jeton fourni est le bon (comparaison en temps constant). */
    public boolean tokenMatches(String token) {
        if (setupToken.length == 0 || token == null) return false;
        return MessageDigest.isEqual(token.strip().getBytes(StandardCharsets.UTF_8), setupToken);
    }

    /** Crée le compte si le jeton est bon et qu'aucun compte n'existe (vérifié sous verrou). */
    @Transactional
    public Outcome createFirstOwner(String token, String username, String password) {
        if (setupToken.length == 0) return Outcome.CLOSED;
        if (!tokenMatches(token)) return Outcome.BAD_TOKEN;

        // Deux installations simultanées : le verrou sérialise la vérification et l'insertion.
        jdbc.execute("LOCK TABLE owner IN EXCLUSIVE MODE");
        if (owners.count() > 0) return Outcome.CLOSED;

        String hash = hashingGate.run(() -> passwordEncoder.encode(password));
        Owner owner = owners.saveAndFlush(new Owner(username, hash));
        // L'univers initial est créé avec le compte (les types natifs sont ajoutés par un déclencheur SQL).
        jdbc.update("INSERT INTO universe (id, owner_id, title) VALUES (?, ?, ?)",
            initialUniverseId, owner.getId(), initialUniverseTitle);
        log.info("Compte propriétaire créé : {}", username);
        return Outcome.CREATED;
    }
}
