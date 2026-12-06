package fr.tlne.api.universe;

import fr.tlne.api.auth.OwnerPrincipal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Point d'accès unique aux univers d'un propriétaire. Toute opération d'administration passe par
 * {@link #requireOwned} avant de toucher aux données : un univers inconnu ou appartenant à un autre
 * propriétaire donne un 404 (jamais 403, réservé au CSRF).
 */
@Component
public class UniverseAccess {

    public record OwnedUniverse(String id, String title) {}

    private final JdbcTemplate jdbc;

    public UniverseAccess(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public OwnedUniverse requireOwned(OwnerPrincipal owner, String universeId) {
        if (owner == null || universeId == null) throw notFound();
        List<OwnedUniverse> found = jdbc.query(
            "SELECT id, title FROM universe WHERE id = ? AND owner_id = ?",
            (rs, i) -> new OwnedUniverse(rs.getString("id"), rs.getString("title")),
            universeId, owner.id());
        if (found.isEmpty()) throw notFound();
        return found.getFirst();
    }

    public List<OwnedUniverse> listOwned(OwnerPrincipal owner) {
        return jdbc.query(
            "SELECT id, title FROM universe WHERE owner_id = ? ORDER BY created_at, id",
            (rs, i) -> new OwnedUniverse(rs.getString("id"), rs.getString("title")),
            owner.id());
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
