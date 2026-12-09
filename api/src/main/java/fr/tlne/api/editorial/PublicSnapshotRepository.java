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

    /** Événement publié d'une frise ; dataJson = data publiée (lue seulement via projection). */
    public record TimelineRow(String id, String title, String excerpt, String dataJson, boolean hasChildren) {}

    public record TrackRow(String id, String title) {}

    /**
     * Un sous-événement publié c est montré dans la frise de son parent publié p si ses décalages sont
     * exprimés dans l'unité publiée de p (sinon il attend que parent et enfants soient republiés ensemble).
     */
    private static final String SAME_UNIT_SQL =
        "COALESCE(%1$s.axis_unit, 'year') = COALESCE(%2$s.data ->> 'childUnit', 'year')";

    public record StoryRow(String id, String title, String summary, String entryId) {}

    private static final String PUBLIC_STORY_SQL = """
        SELECT s.id, s.title, s.summary, p.id FROM public_story s
        LEFT JOIN public_entry p ON p.universe_id = s.universe_id AND p.id = s.entry_id
        WHERE s.universe_id = ?""";

    private static StoryRow storyRow(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new StoryRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4));
    }

    /** Récits publics, dans leur ordre ; entryId seulement si la fiche du récit est publiée. */
    public List<StoryRow> stories(String universeId) {
        return jdbc.query(PUBLIC_STORY_SQL + " ORDER BY s.position, lower(s.title), s.id",
            PublicSnapshotRepository::storyRow, universeId);
    }

    public Optional<StoryRow> story(String universeId, String storyId) {
        return jdbc.query(PUBLIC_STORY_SQL + " AND s.id = ?", PublicSnapshotRepository::storyRow, universeId, storyId)
            .stream().findFirst();
    }

    /**
     * Données publiées de l'événement racine dont eventId descend (par parents publiés), ou vide si la chaîne
     * est rompue par un parent non publié. Les cycles sont refusés à l'import ; la profondeur reste bornée.
     */
    public Optional<String> publishedRootEventData(String universeId, String eventId) {
        return jdbc.queryForList("""
            WITH RECURSIVE chain (id, data, depth) AS (
                SELECT id, data, 0 FROM public_entry WHERE universe_id = ? AND id = ? AND type_id = 'event'
                UNION ALL
                SELECT p.id, p.data, c.depth + 1 FROM chain c
                JOIN public_entry p ON p.universe_id = ? AND p.id = c.data ->> 'parentId' AND p.type_id = 'event'
                WHERE c.depth < 64)
            SELECT data::text FROM chain WHERE data ->> 'parentId' IS NULL LIMIT 1""",
            String.class, universeId, eventId, universeId).stream().findFirst();
    }

    /** Premier récit public (dans l'ordre des récits) parmi storyIdsJson (tableau JSON), ou vide. */
    public Optional<String> firstPublicStory(String universeId, String storyIdsJson) {
        return jdbc.queryForList("""
            SELECT id FROM public_story WHERE universe_id = ? AND ?::jsonb @> jsonb_build_array(id)
            ORDER BY position, lower(title), id LIMIT 1""", String.class, universeId, storyIdsJson)
            .stream().findFirst();
    }

    /** Événements publiés de la chronologie générale (inMainTimeline, vrai par défaut). */
    public List<TimelineRow> mainTimelineEvents(String universeId) {
        return eventsWhere("e.data ->> 'parentId' IS NULL AND COALESCE((e.data ->> 'inMainTimeline')::boolean, true)",
            universeId);
    }

    /** Événements publiés racines d'un récit. */
    public List<TimelineRow> storyTimelineEvents(String universeId, String storyId) {
        return eventsWhere("e.data ->> 'parentId' IS NULL AND e.data -> 'storyIds' @> jsonb_build_array(?::text)",
            universeId, storyId);
    }

    /** Événements publiés de la sous-frise de parentId. */
    public List<TimelineRow> timelineEvents(String universeId, String parentId) {
        String filter = """
            e.data ->> 'parentId' = ? AND EXISTS (SELECT 1 FROM public_entry p WHERE p.universe_id = e.universe_id
                AND p.id = e.data ->> 'parentId' AND p.type_id = 'event' AND %s)""".formatted(SAME_UNIT_SQL.formatted("e", "p"));
        return eventsWhere(filter, universeId, parentId);
    }

    /** Événements publiés de l'univers (premier argument) qui vérifient filter (arguments suivants). */
    private List<TimelineRow> eventsWhere(String filter, Object... args) {
        return jdbc.query("""
            SELECT e.id, e.title, e.excerpt, e.data::text, EXISTS (SELECT 1 FROM public_entry c
                   WHERE c.universe_id = e.universe_id AND c.type_id = 'event' AND c.data ->> 'parentId' = e.id
                     AND %s)
            FROM public_entry e
            WHERE e.universe_id = ? AND e.type_id = 'event' AND %s
            ORDER BY lower(e.title), e.id""".formatted(SAME_UNIT_SQL.formatted("c", "e"), filter),
            (rs, i) -> new TimelineRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getBoolean(5)), args);
    }

    /** Vrai si l'événement publié childId figure dans la frise de son parent publié parentId. */
    public boolean inSubTimeline(String universeId, String childId, String parentId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT EXISTS (SELECT 1 FROM public_entry c JOIN public_entry p ON p.universe_id = c.universe_id
                AND p.id = c.data ->> 'parentId' AND p.type_id = 'event'
                WHERE c.universe_id = ? AND c.id = ? AND p.id = ? AND %s)""".formatted(SAME_UNIT_SQL.formatted("c", "p")),
            Boolean.class, universeId, childId, parentId));
    }

    /** Pistes publiques d'une frise, dans leur ordre (puis titre, puis id). */
    public List<TrackRow> timelineTracks(String universeId, String parentId) {
        return jdbc.query("""
            SELECT id, title FROM public_track
            WHERE universe_id = ? AND parent_event_id IS NOT DISTINCT FROM ?
            ORDER BY position, lower(title), id""",
            (rs, i) -> new TrackRow(rs.getString(1), rs.getString(2)), universeId, parentId);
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
        // La piste d'un événement est publiée avec lui (titre et ordre courants), jamais seule.
        jdbc.update("""
            INSERT INTO public_track (universe_id, id, title, parent_event_id, position)
            SELECT t.universe_id, t.id, t.title, t.parent_event_id, t.position
            FROM entry e JOIN track t ON t.universe_id = e.universe_id AND t.id = e.data ->> 'trackId'
            WHERE e.universe_id = ? AND e.id = ? AND e.type_id = 'event'
            ON CONFLICT (universe_id, id) DO UPDATE SET title = EXCLUDED.title,
                parent_event_id = EXCLUDED.parent_event_id, position = EXCLUDED.position
            """, universeId, entryId);
        jdbc.update("""
            UPDATE public_entry pe SET axis_unit = (SELECT p.data ->> 'childUnit' FROM entry p
                WHERE p.universe_id = pe.universe_id AND p.id = pe.data ->> 'parentId')
            WHERE pe.universe_id = ? AND pe.id = ?""", universeId, entryId);
        purgeUnusedTracks(universeId);
        // Un récit devient public avec le premier événement publié qui le cite ; ensuite, ses retouches
        // attendent sa publication explicite (publishStory, republishStories) : DO NOTHING.
        jdbc.update(COPY_STORIES_SQL.formatted("""
            EXISTS (SELECT 1 FROM entry e WHERE e.universe_id = s.universe_id AND e.id = ? AND e.type_id = 'event'
                AND e.data ->> 'parentId' IS NULL AND e.data -> 'storyIds' @> jsonb_build_array(s.id))""", "NOTHING"),
            universeId, entryId);
        purgeUnusedStories(universeId);
        jdbc.update("DELETE FROM public_mention WHERE universe_id = ? AND source_id = ?", universeId, entryId);
        List<Object[]> rows = mentionTargets.stream().map(t -> new Object[] {universeId, entryId, t}).toList();
        if (!rows.isEmpty()) {
            jdbc.batchUpdate("INSERT INTO public_mention (universe_id, source_id, target_id) VALUES (?, ?, ?)", rows);
        }
    }

    /** Retire une fiche de l'instantané (ses mentions publiées partent avec elle). */
    public void unpublishEntry(String universeId, String entryId) {
        jdbc.update("DELETE FROM public_entry WHERE universe_id = ? AND id = ?", universeId, entryId);
        purgeUnusedTracks(universeId);
        purgeUnusedStories(universeId);
    }

    /** Un récit cité par un événement publié : publie sa version courante. Faux s'il n'est cité par aucun. */
    public boolean publishStory(String universeId, String storyId) {
        return jdbc.update(COPY_STORIES_SQL.formatted("s.id = ? AND " + STORY_USED_SQL, UPDATE_STORY_SQL),
            universeId, storyId) > 0;
    }

    /** « Tout publier » : les récits déjà publics reprennent leur version courante. */
    public void republishStories(String universeId) {
        jdbc.update(COPY_STORIES_SQL.formatted(
            "EXISTS (SELECT 1 FROM public_story p WHERE p.universe_id = s.universe_id AND p.id = s.id)",
            UPDATE_STORY_SQL), universeId);
    }

    /**
     * Récit supprimé : retiré des événements publiés (même retrait que dans l'état de travail, qui reste donc
     * identique : rien ne passe en « modifié ») et de l'instantané.
     */
    public void removeStory(String universeId, String storyId) {
        jdbc.update("""
            UPDATE public_entry SET data = jsonb_set(data, '{storyIds}', (data -> 'storyIds') - ?::text)
            WHERE universe_id = ? AND type_id = 'event' AND data -> 'storyIds' @> jsonb_build_array(?::text)
            """, storyId, universeId, storyId);
        jdbc.update("DELETE FROM public_story WHERE universe_id = ? AND id = ?", universeId, storyId);
    }

    /** Copie des récits (de l'univers, filtrés par %1$s) dans l'instantané ; conflit : DO %2$s. */
    private static final String COPY_STORIES_SQL = """
        INSERT INTO public_story (universe_id, id, title, summary, entry_id, position)
        SELECT s.universe_id, s.id, s.title, s.summary, s.entry_id, s.position FROM story s
        WHERE s.universe_id = ? AND %1$s
        ON CONFLICT (universe_id, id) DO %2$s""";

    private static final String UPDATE_STORY_SQL = """
        UPDATE SET title = EXCLUDED.title, summary = EXCLUDED.summary, entry_id = EXCLUDED.entry_id,
            position = EXCLUDED.position""";

    private static final String STORY_USED_SQL = """
        EXISTS (SELECT 1 FROM public_entry e WHERE e.universe_id = s.universe_id AND e.type_id = 'event'
            AND e.data ->> 'parentId' IS NULL AND e.data -> 'storyIds' @> jsonb_build_array(s.id))""";

    /** Comme les pistes : un récit qu'aucun événement publié ne cite plus sort de l'instantané. */
    private void purgeUnusedStories(String universeId) {
        jdbc.update("DELETE FROM public_story s WHERE s.universe_id = ? AND NOT " + STORY_USED_SQL, universeId);
    }

    /** public_* = ce qui est publié : une piste qu'aucun événement publié n'utilise plus en sort. */
    private void purgeUnusedTracks(String universeId) {
        jdbc.update("""
            DELETE FROM public_track pt WHERE pt.universe_id = ? AND NOT EXISTS (SELECT 1 FROM public_entry e
                WHERE e.universe_id = pt.universe_id AND e.type_id = 'event' AND e.data ->> 'trackId' = pt.id)
            """, universeId);
    }

}
