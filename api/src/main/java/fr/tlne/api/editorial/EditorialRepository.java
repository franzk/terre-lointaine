package fr.tlne.api.editorial;

import fr.tlne.api.editorial.EditorialState.EntryRecord;
import fr.tlne.api.editorial.EditorialState.ParentageRecord;
import fr.tlne.api.editorial.EditorialState.StoryRecord;
import fr.tlne.api.editorial.EditorialState.TrackRecord;
import fr.tlne.api.editorial.EditorialState.TreeRecord;
import fr.tlne.api.editorial.EditorialState.TypeRecord;
import fr.tlne.api.editorial.EditorialState.UnionRecord;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Optional;
import java.time.Instant;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * Accès SQL à l'état de travail. Chaque requête porte l'univers : l'appelant a vérifié au préalable
 * qu'il appartient au propriétaire connecté (UniverseAccess). JDBC plutôt que JPA : clés composites,
 * JSONB et écritures en lot.
 */
@Repository
public class EditorialRepository {

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    public EditorialRepository(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public EditorialState load(String universeId) {
        EditorialState state = new EditorialState();
        jdbc.query("SELECT id, label FROM entry_type WHERE universe_id = ? AND NOT native ORDER BY id",
            rs -> { state.customTypes.put(rs.getString(1), new TypeRecord(rs.getString(1), rs.getString(2))); },
            universeId);
        jdbc.query("SELECT id, type_id, title, body_markdown, data::text FROM entry WHERE universe_id = ? ORDER BY id",
            rs -> {
                state.entries.put(rs.getString(1), new EntryRecord(rs.getString(1), rs.getString(2),
                    rs.getString(3), rs.getString(4), json.readTree(rs.getString(5))));
            },
            universeId);
        jdbc.query("SELECT parent_id, child_id FROM parentage WHERE universe_id = ? ORDER BY parent_id, child_id",
            rs -> { state.parentages.add(new ParentageRecord(rs.getString(1), rs.getString(2))); },
            universeId);
        jdbc.query("SELECT first_id, second_id FROM partnership WHERE universe_id = ? ORDER BY first_id, second_id",
            rs -> { state.unions.add(new UnionRecord(rs.getString(1), rs.getString(2))); },
            universeId);
        Map<String, List<String>> members = new LinkedHashMap<>();
        jdbc.query("SELECT tree_id, character_id FROM family_tree_member WHERE universe_id = ? ORDER BY tree_id, position",
            rs -> { members.computeIfAbsent(rs.getString(1), k -> new ArrayList<>()).add(rs.getString(2)); },
            universeId);
        jdbc.query("SELECT id, title FROM family_tree WHERE universe_id = ? ORDER BY id",
            rs -> {
                String id = rs.getString(1);
                state.trees.put(id, new TreeRecord(id, rs.getString(2), List.copyOf(members.getOrDefault(id, List.of()))));
            },
            universeId);
        jdbc.query("SELECT id, title, parent_event_id, position FROM track WHERE universe_id = ? ORDER BY id",
            rs -> {
                state.tracks.put(rs.getString(1),
                    new TrackRecord(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4)));
            },
            universeId);
        jdbc.query("SELECT id, title, summary, entry_id, position FROM story WHERE universe_id = ? ORDER BY id",
            rs -> {
                state.stories.put(rs.getString(1), new StoryRecord(rs.getString(1), rs.getString(2),
                    rs.getString(3), rs.getString(4), rs.getInt(5)));
            },
            universeId);
        return state;
    }

    /**
     * État de publication d'une fiche e jointe (LEFT JOIN) à sa version publique p.
     * Seule définition de « modifiée depuis la publication » : ajouter ici toute nouvelle colonne publiée.
     */
    public static final String STATE_SQL = """
        CASE WHEN p.id IS NULL THEN 'DRAFT'
             WHEN (e.type_id, e.title, e.body_markdown, e.data) IS DISTINCT FROM (p.type_id, p.title, p.body_markdown, p.data)
             THEN 'MODIFIED' ELSE 'PUBLISHED' END""";

    private static final String WITH_STATE = """
        FROM entry e LEFT JOIN public_entry p ON p.universe_id = e.universe_id AND p.id = e.id
        WHERE e.universe_id = ?""";

    /** État d'une fiche vu de l'administration. */
    public enum PublicationState { DRAFT, PUBLISHED, MODIFIED }

    public record TypeSummary(String id, String label, boolean nativeType) {}

    public record EntrySummary(String id, String typeId, String title, PublicationState state, Instant updatedAt) {}

    public record WorkingEntry(String id, String typeId, String typeLabel, String title, PublicationState state,
                               String bodyMarkdown) {}

    public List<TypeSummary> types(String universeId) {
        return jdbc.query("SELECT id, label, native FROM entry_type WHERE universe_id = ? ORDER BY NOT native, label, id",
            (rs, i) -> new TypeSummary(rs.getString(1), rs.getString(2), rs.getBoolean(3)), universeId);
    }

    public List<EntrySummary> entrySummaries(String universeId) {
        return jdbc.query("SELECT e.id, e.type_id, e.title, " + STATE_SQL + ", e.updated_at " + WITH_STATE
                + " ORDER BY lower(e.title), e.id",
            (rs, i) -> new EntrySummary(rs.getString(1), rs.getString(2), rs.getString(3),
                PublicationState.valueOf(rs.getString(4)), rs.getTimestamp(5).toInstant()),
            universeId);
    }

    public Optional<WorkingEntry> workingEntry(String universeId, String entryId) {
        return jdbc.query("""
            SELECT e.id, e.type_id, t.label, e.title, %s, e.body_markdown
            FROM entry e
            JOIN entry_type t ON t.universe_id = e.universe_id AND t.id = e.type_id
            LEFT JOIN public_entry p ON p.universe_id = e.universe_id AND p.id = e.id
            WHERE e.universe_id = ? AND e.id = ?""".formatted(STATE_SQL),
            (rs, i) -> new WorkingEntry(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                PublicationState.valueOf(rs.getString(5)), rs.getString(6)),
            universeId, entryId).stream().findFirst();
    }

    public Map<String, String> workingTitles(String universeId) {
        Map<String, String> titles = new HashMap<>();
        jdbc.query("SELECT id, title FROM entry WHERE universe_id = ?",
            rs -> { titles.put(rs.getString(1), rs.getString(2)); }, universeId);
        return titles;
    }

    /** Fiches en brouillon ou modifiées depuis leur publication. */
    public List<String> entriesToPublish(String universeId) {
        return jdbc.queryForList("SELECT e.id " + WITH_STATE + " AND " + STATE_SQL + " <> 'PUBLISHED' ORDER BY e.id",
            String.class, universeId);
    }

    /** Fiches publiées dont la version de travail diffère de la version publique. */
    public Set<String> entriesWithUnpublishedChanges(String universeId) {
        return new HashSet<>(jdbc.queryForList("SELECT e.id " + WITH_STATE + " AND " + STATE_SQL + " = 'MODIFIED'",
            String.class, universeId));
    }

    public Set<String> publishedEntryIds(String universeId) {
        return new HashSet<>(jdbc.queryForList(
            "SELECT id FROM public_entry WHERE universe_id = ?", String.class, universeId));
    }

    /**
     * Verrouille l'univers pour la durée de la transaction et renvoie sa révision.
     * La révision est avancée par déclencheur SQL à chaque écriture de l'état de travail (migration V3).
     */
    public long lockRevision(String universeId) {
        return jdbc.queryForObject("SELECT revision FROM universe WHERE id = ? FOR UPDATE", Long.class, universeId);
    }

    public long revision(String universeId) {
        return jdbc.queryForObject("SELECT revision FROM universe WHERE id = ?", Long.class, universeId);
    }

    private <T> void batch(String sql, Collection<T> rows, java.util.function.Function<T, Object[]> values) {
        if (rows.isEmpty()) return;
        jdbc.batchUpdate(sql, rows.stream().map(values).toList());
    }

    public void upsertTypes(String universeId, Collection<TypeRecord> types) {
        batch("""
            INSERT INTO entry_type (universe_id, id, label) VALUES (?, ?, ?)
            ON CONFLICT (universe_id, id) DO UPDATE SET label = EXCLUDED.label WHERE NOT entry_type.native
            """, types, t -> new Object[] {universeId, t.id(), t.label()});
    }

    public void upsertEntries(String universeId, Collection<EntryRecord> entries) {
        batch("""
            INSERT INTO entry (universe_id, id, type_id, title, body_markdown, data) VALUES (?, ?, ?, ?, ?, ?::jsonb)
            ON CONFLICT (universe_id, id) DO UPDATE SET
                type_id = EXCLUDED.type_id, title = EXCLUDED.title, body_markdown = EXCLUDED.body_markdown,
                data = EXCLUDED.data, updated_at = now()
            """, entries, e -> new Object[] {universeId, e.id(), e.typeId(), e.title(), e.bodyMarkdown(), json.writeValueAsString(e.data())});
    }

    public void upsertTracks(String universeId, Collection<TrackRecord> tracks) {
        batch("""
            INSERT INTO track (universe_id, id, title, parent_event_id, position) VALUES (?, ?, ?, ?, ?)
            ON CONFLICT (universe_id, id) DO UPDATE SET
                title = EXCLUDED.title, parent_event_id = EXCLUDED.parent_event_id, position = EXCLUDED.position
            """, tracks, t -> new Object[] {universeId, t.id(), t.title(), t.parentEventId(), t.order()});
    }

    public void upsertStories(String universeId, Collection<StoryRecord> stories) {
        batch("""
            INSERT INTO story (universe_id, id, title, summary, entry_id, position) VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT (universe_id, id) DO UPDATE SET title = EXCLUDED.title, summary = EXCLUDED.summary,
                entry_id = EXCLUDED.entry_id, position = EXCLUDED.position
            """, stories, s -> new Object[] {universeId, s.id(), s.title(), s.summary(), s.entryId(), s.order()});
    }

    /** Un arbre fourni remplace sa sélection de personnages. */
    public void upsertTrees(String universeId, Collection<TreeRecord> trees) {
        batch("""
            INSERT INTO family_tree (universe_id, id, title) VALUES (?, ?, ?)
            ON CONFLICT (universe_id, id) DO UPDATE SET title = EXCLUDED.title
            """, trees, t -> new Object[] {universeId, t.id(), t.title()});
        batch("DELETE FROM family_tree_member WHERE universe_id = ? AND tree_id = ?", trees, t -> new Object[] {universeId, t.id()});
        List<Object[]> members = new ArrayList<>();
        for (TreeRecord tree : trees) {
            for (int i = 0; i < tree.characterIds().size(); i++) {
                members.add(new Object[] {universeId, tree.id(), tree.characterIds().get(i), i});
            }
        }
        if (!members.isEmpty()) jdbc.batchUpdate(
            "INSERT INTO family_tree_member (universe_id, tree_id, character_id, position) VALUES (?, ?, ?, ?)",
            members);
    }

    public void addParentages(String universeId, Collection<ParentageRecord> parentages) {
        batch("""
            INSERT INTO parentage (universe_id, parent_id, child_id) VALUES (?, ?, ?) ON CONFLICT DO NOTHING
            """, parentages, p -> new Object[] {universeId, p.parentId(), p.childId()});
    }

    public void addUnions(String universeId, Collection<UnionRecord> unions) {
        batch("""
            INSERT INTO partnership (universe_id, first_id, second_id) VALUES (?, ?, ?) ON CONFLICT DO NOTHING
            """, unions, u -> new Object[] {universeId, u.firstId(), u.secondId()});
    }
}
