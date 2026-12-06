package fr.tlne.api.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Limite les essais de connexion et d'installation, sur une fenêtre glissante de 15 minutes.
 *
 * <ul>
 *   <li>Par adresse IP : {@link #MAX_PER_IP} essais.</li>
 *   <li>Pour tout le site : {@link #MAX_GLOBAL} essais (attaque répartie sur beaucoup d'adresses).
 *       Un appareil connu (cookie TL_DEVICE) n'est pas soumis à ce plafond : une attaque répartie
 *       ne peut pas empêcher le propriétaire de se reconnecter depuis son téléphone habituel.</li>
 * </ul>
 *
 * Ce sont les ESSAIS qui sont comptés, réservés de façon atomique avant de vérifier le mot de passe :
 * des requêtes simultanées ne peuvent pas passer toutes avant que les échecs soient enregistrés.
 * Un essai réussi est rendu. Avec des mots de passe de 12 caractères minimum, ces plafonds rendent
 * la force brute vaine.
 */
@Component
public class LoginThrottle {

    static final int MAX_PER_IP = 10;
    static final int MAX_GLOBAL = 100;
    static final Duration WINDOW = Duration.ofMinutes(15);
    /** Borne la mémoire si un très grand nombre d'adresses tentent leur chance. */
    static final int MAX_TRACKED_IPS = 10_000;

    private final Clock clock;
    private final Map<String, Deque<Instant>> perIp = new HashMap<>();
    private final Deque<Instant> global = new ArrayDeque<>();

    @Autowired
    public LoginThrottle() {
        this(Clock.systemUTC());
    }

    LoginThrottle(Clock clock) {
        this.clock = clock;
    }

    /** Un essai réservé. À rendre avec {@link #release} s'il a réussi. */
    public record Attempt(String ip, Instant at, boolean countedGlobally) {}

    /** Réserve un essai, ou renvoie null si la limite est atteinte. */
    public synchronized Attempt tryAcquire(String ip, boolean knownDevice) {
        Instant now = clock.instant();
        prune(now);
        Deque<Instant> mine = perIp.get(ip);
        if (mine != null && mine.size() >= MAX_PER_IP) return null;
        if (!knownDevice && global.size() >= MAX_GLOBAL) return null;
        if (mine == null) {
            if (perIp.size() >= MAX_TRACKED_IPS) return null;
            mine = new ArrayDeque<>();
            perIp.put(ip, mine);
        }
        mine.addLast(now);
        if (!knownDevice) global.addLast(now);
        return new Attempt(ip, now, !knownDevice);
    }

    /** Rend un essai réussi : il ne compte pas contre le propriétaire. */
    public synchronized void release(Attempt attempt) {
        Deque<Instant> mine = perIp.get(attempt.ip());
        if (mine != null) {
            mine.removeLastOccurrence(attempt.at());
            if (mine.isEmpty()) perIp.remove(attempt.ip());
        }
        if (attempt.countedGlobally()) global.removeLastOccurrence(attempt.at());
    }

    public synchronized void reset() {
        perIp.clear();
        global.clear();
    }

    private void prune(Instant now) {
        Instant limit = now.minus(WINDOW);
        while (!global.isEmpty() && global.peekFirst().isBefore(limit)) global.removeFirst();
        for (Iterator<Deque<Instant>> it = perIp.values().iterator(); it.hasNext(); ) {
            Deque<Instant> attempts = it.next();
            while (!attempts.isEmpty() && attempts.peekFirst().isBefore(limit)) attempts.removeFirst();
            if (attempts.isEmpty()) it.remove();
        }
    }
}
