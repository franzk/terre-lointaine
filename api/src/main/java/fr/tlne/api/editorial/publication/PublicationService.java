package fr.tlne.api.editorial.publication;

import fr.tlne.api.editorial.markdown.EditorialMarkdown;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Publication : copie la version de travail d'une fiche dans l'instantané public (public_entry),
 * avec le libellé de son type et ses mentions. Dépublier la retire de toutes les vues publiques.
 * L'univers doit avoir été vérifié au préalable (UniverseAccess).
 */
@Service
public class PublicationService {

    /** État d'une fiche vu de l'administration. */
    public enum State { DRAFT, PUBLISHED, MODIFIED }

    /** Expression SQL de l'état, pour une fiche e jointe (LEFT JOIN) à sa version publique p. */
    static final String STATE_SQL = """
        CASE WHEN p.id IS NULL THEN 'DRAFT'
             WHEN (e.type_id, e.title, e.body_markdown, e.data) IS DISTINCT FROM (p.type_id, p.title, p.body_markdown, p.data)
             THEN 'MODIFIED' ELSE 'PUBLISHED' END""";

    private final JdbcTemplate jdbc;

    public PublicationService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Publie une fiche ; faux si elle n'existe pas dans cet univers. */
    @Transactional
    public boolean publish(String universeId, String entryId) {
        return publishAll(universeId, List.of(entryId)) == 1;
    }

    /** Publie toutes les fiches en brouillon ou modifiées ; renvoie leur nombre. */
    @Transactional
    public int publishPending(String universeId) {
        List<String> pending = jdbc.queryForList("""
            SELECT e.id FROM entry e
            LEFT JOIN public_entry p ON p.universe_id = e.universe_id AND p.id = e.id
            WHERE e.universe_id = ? AND (%s) <> 'PUBLISHED'
            ORDER BY e.id""".formatted(STATE_SQL), String.class, universeId);
        return publishAll(universeId, pending);
    }

    @Transactional
    public boolean unpublish(String universeId, String entryId) {
        // Les mentions publiées de la fiche partent avec elle (ON DELETE CASCADE).
        jdbc.update("DELETE FROM public_entry WHERE universe_id = ? AND id = ?", universeId, entryId);
        Integer exists = jdbc.queryForObject("SELECT count(*) FROM entry WHERE universe_id = ? AND id = ?",
            Integer.class, universeId, entryId);
        return exists != null && exists > 0;
    }

    private int publishAll(String universeId, List<String> ids) {
        int count = 0;
        for (String id : ids) {
            List<String[]> rows = jdbc.query(
                "SELECT type_id, body_markdown FROM entry WHERE universe_id = ? AND id = ? FOR UPDATE",
                (rs, i) -> new String[] {rs.getString(1), rs.getString(2)}, universeId, id);
            if (rows.isEmpty()) continue;
            String typeId = rows.getFirst()[0];
            String body = rows.getFirst()[1];
            // Pas de titre de fiche dans l'extrait : il pourrait être celui d'une fiche non publiée.
            String excerpt = EditorialMarkdown.excerpt(body, Map.of());
            jdbc.update("""
                INSERT INTO public_entry (universe_id, id, type_id, title, body_markdown, data, excerpt, published_at)
                SELECT universe_id, id, type_id, title, body_markdown, data, ?, now()
                FROM entry WHERE universe_id = ? AND id = ?
                ON CONFLICT (universe_id, id) DO UPDATE SET
                    type_id = EXCLUDED.type_id, title = EXCLUDED.title, body_markdown = EXCLUDED.body_markdown,
                    data = EXCLUDED.data, excerpt = EXCLUDED.excerpt, published_at = now()
                """, excerpt, universeId, id);
            jdbc.update("""
                INSERT INTO public_type (universe_id, id, label)
                SELECT universe_id, id, label FROM entry_type WHERE universe_id = ? AND id = ?
                ON CONFLICT (universe_id, id) DO UPDATE SET label = EXCLUDED.label
                """, universeId, typeId);
            jdbc.update("DELETE FROM public_mention WHERE universe_id = ? AND source_id = ?", universeId, id);
            List<Object[]> mentions = EditorialMarkdown.analyse(body).mentionTargets().stream()
                .map(target -> new Object[] {universeId, id, target})
                .toList();
            if (!mentions.isEmpty()) {
                jdbc.batchUpdate("INSERT INTO public_mention (universe_id, source_id, target_id) VALUES (?, ?, ?)",
                    mentions);
            }
            count++;
        }
        return count;
    }
}
