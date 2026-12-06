package fr.tlne.api.editorial;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Instantané public (public_entry, public_type, public_mention) : écrit seulement à la publication,
 * seul lu par /api/public/**. Chaque requête porte l'univers.
 */
@Repository
public class PublicSnapshotRepository {

    public record TypeTile(String id, String label, boolean nativeType, int count) {}

    public record EntryCard(String id, String title, String excerpt) {}

    public record PublicEntry(String id, String typeId, String typeLabel, String title, String bodyMarkdown,
                              String dataJson) {}

    public record Backlink(String id, String title, String typeLabel) {}

    /** Libellé public d'un type : natif (fixe) ou copié à la publication. */
    private static final String TYPE_LABEL_SQL = """
        COALESCE((SELECT label FROM entry_type t WHERE t.universe_id = %1$s.universe_id AND t.id = %1$s.type_id AND t.native),
                 (SELECT label FROM public_type t WHERE t.universe_id = %1$s.universe_id AND t.id = %1$s.type_id))""";

    private final JdbcTemplate jdbc;

    public PublicSnapshotRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // --- Lecture publique ---

    public Optional<String> universeTitle(String universeId) {
        return jdbc.queryForList("SELECT title FROM universe WHERE id = ?", String.class, universeId)
            .stream().findFirst();
    }

    /** Types natifs (toujours, même vides) et types libres ayant au moins une fiche publiée. */
    public List<TypeTile> typeTiles(String universeId) {
        return jdbc.query("""
            SELECT t.id, t.label, true, (SELECT count(*) FROM public_entry p
                   WHERE p.universe_id = t.universe_id AND p.type_id = t.id)
            FROM entry_type t WHERE t.universe_id = ? AND t.native
            UNION ALL
            SELECT pt.id, pt.label, false, count(p.id)
            FROM public_type pt JOIN public_entry p ON p.universe_id = pt.universe_id AND p.type_id = pt.id
            WHERE pt.universe_id = ?
              AND NOT EXISTS (SELECT 1 FROM entry_type n WHERE n.universe_id = pt.universe_id AND n.id = pt.id AND n.native)
            GROUP BY pt.id, pt.label
            """,
            (rs, i) -> new TypeTile(rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getInt(4)),
            universeId, universeId);
    }

    /** Libellé public d'un type, s'il est natif ou a des fiches publiées. */
    public Optional<TypeTile> typeTile(String universeId, String typeId) {
        return typeTiles(universeId).stream().filter(t -> t.id().equals(typeId) && (t.nativeType() || t.count() > 0))
            .findFirst();
    }

    public List<EntryCard> entryCards(String universeId, String typeId) {
        return jdbc.query("""
            SELECT id, title, excerpt FROM public_entry WHERE universe_id = ? AND type_id = ?
            ORDER BY lower(title), id""",
            (rs, i) -> new EntryCard(rs.getString(1), rs.getString(2), rs.getString(3)), universeId, typeId);
    }

    public Optional<PublicEntry> entry(String universeId, String entryId) {
        return jdbc.query("""
            SELECT e.id, e.type_id, %s, e.title, e.body_markdown, e.data::text
            FROM public_entry e WHERE e.universe_id = ? AND e.id = ?""".formatted(TYPE_LABEL_SQL.formatted("e")),
            (rs, i) -> new PublicEntry(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getString(5), rs.getString(6)),
            universeId, entryId).stream().findFirst();
    }

    /** Titres publics des fiches publiées que mentionne une fiche publiée. */
    public Map<String, String> mentionedTitles(String universeId, String sourceId) {
        Map<String, String> titles = new HashMap<>();
        jdbc.query("""
            SELECT p.id, p.title FROM public_mention m
            JOIN public_entry p ON p.universe_id = m.universe_id AND p.id = m.target_id
            WHERE m.universe_id = ? AND m.source_id = ?""",
            rs -> { titles.put(rs.getString(1), rs.getString(2)); }, universeId, sourceId);
        return titles;
    }

    public List<Backlink> backlinks(String universeId, String targetId) {
        return jdbc.query("""
            SELECT s.id, s.title, %s FROM public_mention m
            JOIN public_entry s ON s.universe_id = m.universe_id AND s.id = m.source_id
            WHERE m.universe_id = ? AND m.target_id = ? AND s.id <> m.target_id
            ORDER BY lower(s.title), s.id""".formatted(TYPE_LABEL_SQL.formatted("s")),
            (rs, i) -> new Backlink(rs.getString(1), rs.getString(2), rs.getString(3)), universeId, targetId);
    }

    // --- Publication ---

    /** Copie la version de travail (verrouillée) dans l'instantané ; vide si la fiche n'existe pas. */
    public Optional<String[]> lockWorkingEntry(String universeId, String entryId) {
        return jdbc.query("SELECT type_id, body_markdown FROM entry WHERE universe_id = ? AND id = ? FOR UPDATE",
            (rs, i) -> new String[] {rs.getString(1), rs.getString(2)}, universeId, entryId).stream().findFirst();
    }

    public void publishEntry(String universeId, String entryId, String typeId, String excerpt,
                             Collection<String> mentionTargets) {
        jdbc.update("""
            INSERT INTO public_entry (universe_id, id, type_id, title, body_markdown, data, excerpt, published_at)
            SELECT universe_id, id, type_id, title, body_markdown, data, ?, now()
            FROM entry WHERE universe_id = ? AND id = ?
            ON CONFLICT (universe_id, id) DO UPDATE SET
                type_id = EXCLUDED.type_id, title = EXCLUDED.title, body_markdown = EXCLUDED.body_markdown,
                data = EXCLUDED.data, excerpt = EXCLUDED.excerpt, published_at = now()
            """, excerpt, universeId, entryId);
        jdbc.update("""
            INSERT INTO public_type (universe_id, id, label)
            SELECT universe_id, id, label FROM entry_type WHERE universe_id = ? AND id = ?
            ON CONFLICT (universe_id, id) DO UPDATE SET label = EXCLUDED.label
            """, universeId, typeId);
        jdbc.update("DELETE FROM public_mention WHERE universe_id = ? AND source_id = ?", universeId, entryId);
        List<Object[]> rows = mentionTargets.stream().map(t -> new Object[] {universeId, entryId, t}).toList();
        if (!rows.isEmpty()) {
            jdbc.batchUpdate("INSERT INTO public_mention (universe_id, source_id, target_id) VALUES (?, ?, ?)", rows);
        }
    }

    /** Retire une fiche de l'instantané (ses mentions publiées partent avec elle). */
    public void unpublishEntry(String universeId, String entryId) {
        jdbc.update("DELETE FROM public_entry WHERE universe_id = ? AND id = ?", universeId, entryId);
    }
}
