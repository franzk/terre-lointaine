package fr.tlne.api.editorial;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * Récits (état de travail) et rattachement des événements racines (data.storyIds, data.inMainTimeline).
 * Chaque requête porte l'univers : l'appelant a vérifié qu'il appartient au propriétaire (UniverseAccess).
 */
@Repository
public class StoryRepository {

    /** state : DRAFT (jamais publié), PUBLISHED, MODIFIED (copie publique différente). */
    public record Story(String id, String title, String summary, String entryId, int order, String state) {}

    /** startJson : date du contrat (JSON brut), ou null. */
    public record RootEvent(String id, String title, String startJson, boolean inMainTimeline, List<String> storyIds) {}

    private static final String STORY_SQL = """
        SELECT s.id, s.title, s.summary, s.entry_id, s.position,
               CASE WHEN p.id IS NULL THEN 'DRAFT'
                    WHEN (s.title, s.summary, s.entry_id, s.position) IS DISTINCT FROM (p.title, p.summary, p.entry_id, p.position)
                    THEN 'MODIFIED' ELSE 'PUBLISHED' END
        FROM story s LEFT JOIN public_story p ON p.universe_id = s.universe_id AND p.id = s.id
        WHERE s.universe_id = ?""";

    private static final String ROOT_EVENT_SQL = """
        SELECT id, title, data -> 'start', COALESCE((data ->> 'inMainTimeline')::boolean, true),
               COALESCE(data -> 'storyIds', '[]'::jsonb)::text
        FROM entry WHERE universe_id = ? AND type_id = 'event' AND data ->> 'parentId' IS NULL""";

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    public StoryRepository(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public List<Story> stories(String universeId) {
        return jdbc.query(STORY_SQL + " ORDER BY s.position, lower(s.title), s.id", this::story, universeId);
    }

    public Optional<Story> story(String universeId, String storyId) {
        return jdbc.query(STORY_SQL + " AND s.id = ?", this::story, universeId, storyId).stream().findFirst();
    }

    /** Identifiants de récits connus parmi ids. */
    public Set<String> existing(String universeId, Collection<String> ids) {
        return new HashSet<>(jdbc.queryForList(
            "SELECT id FROM story WHERE universe_id = ? AND ?::jsonb @> jsonb_build_array(id)",
            String.class, universeId, json.writeValueAsString(ids)));
    }

    /** Identifiants déjà pris qui commencent par prefix. */
    public Set<String> idsStartingWith(String universeId, String prefix) {
        return new HashSet<>(jdbc.queryForList("SELECT id FROM story WHERE universe_id = ? AND starts_with(id, ?)",
            String.class, universeId, prefix));
    }

    public int nextPosition(String universeId) {
        return jdbc.queryForObject("SELECT COALESCE(max(position) + 1, 0) FROM story WHERE universe_id = ?",
            Integer.class, universeId);
    }

    public void insert(String universeId, String id, String title, String summary, String entryId, int order) {
        jdbc.update("INSERT INTO story (universe_id, id, title, summary, entry_id, position) VALUES (?, ?, ?, ?, ?, ?)",
            universeId, id, title, summary, entryId, order);
    }

    public void update(String universeId, String id, String title, String summary, String entryId, int order) {
        jdbc.update("UPDATE story SET title = ?, summary = ?, entry_id = ?, position = ? WHERE universe_id = ? AND id = ?",
            title, summary, entryId, order, universeId, id);
    }

    /**
     * Supprime un récit de l'état de travail et le retire des événements de travail (l'instantané est
     * traité par PublicSnapshotRepository.removeStory, dans la même transaction).
     */
    public void delete(String universeId, String storyId) {
        jdbc.update("""
            UPDATE entry SET data = jsonb_set(data, '{storyIds}', (data -> 'storyIds') - ?::text)
            WHERE universe_id = ? AND type_id = 'event' AND data -> 'storyIds' @> jsonb_build_array(?::text)
            """, storyId, universeId, storyId);
        jdbc.update("DELETE FROM story WHERE universe_id = ? AND id = ?", universeId, storyId);
    }

    /** Événements de la frise principale, dans l'ordre chronologique, non datés à la fin. */
    public List<RootEvent> rootEvents(String universeId) {
        return jdbc.query(ROOT_EVENT_SQL + " ORDER BY (data -> 'start' ->> 'value')::bigint NULLS LAST, lower(title), id",
            this::rootEvent, universeId);
    }

    public Optional<RootEvent> rootEvent(String universeId, String eventId) {
        return jdbc.query(ROOT_EVENT_SQL + " AND id = ?", this::rootEvent, universeId, eventId).stream().findFirst();
    }

    /** storyIds : déjà validés et triés. */
    public void setTimelines(String universeId, String eventId, boolean inMainTimeline, List<String> storyIds) {
        jdbc.update("""
            UPDATE entry SET data = data || jsonb_build_object('inMainTimeline', ?, 'storyIds', ?::jsonb), updated_at = now()
            WHERE universe_id = ? AND id = ?""",
            inMainTimeline, json.writeValueAsString(storyIds), universeId, eventId);
    }

    private Story story(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new Story(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getString(6));
    }

    private RootEvent rootEvent(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new RootEvent(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBoolean(4),
            List.of(json.readValue(rs.getString(5), String[].class)));
    }
}
