package fr.tlne.api.editorial;

import fr.tlne.api.editorial.EditorialState.EntryRecord;
import fr.tlne.api.editorial.EditorialState.ParentageRecord;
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
        return state;
    }

    /** Fiches publiées dont la version de travail diffère de la version publique. */
    public Set<String> entriesWithUnpublishedChanges(String universeId) {
        return new HashSet<>(jdbc.queryForList("""
            SELECT e.id FROM entry e
            JOIN public_entry p ON p.universe_id = e.universe_id AND p.id = e.id
            WHERE e.universe_id = ?
              AND (e.type_id, e.title, e.body_markdown, e.data) IS DISTINCT FROM (p.type_id, p.title, p.body_markdown, p.data)
            """, String.class, universeId));
    }

    public Set<String> publishedEntryIds(String universeId) {
        return new HashSet<>(jdbc.queryForList(
            "SELECT id FROM public_entry WHERE universe_id = ?", String.class, universeId));
    }

    /** Verrouille l'univers pour la durée de la transaction et renvoie sa révision. */
    public long lockRevision(String universeId) {
        return jdbc.queryForObject("SELECT revision FROM universe WHERE id = ? FOR UPDATE", Long.class, universeId);
    }

    public long revision(String universeId) {
        return jdbc.queryForObject("SELECT revision FROM universe WHERE id = ?", Long.class, universeId);
    }

    public void bumpRevision(String universeId) {
        jdbc.update("UPDATE universe SET revision = revision + 1 WHERE id = ?", universeId);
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
