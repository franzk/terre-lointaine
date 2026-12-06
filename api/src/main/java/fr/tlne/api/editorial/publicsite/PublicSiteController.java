package fr.tlne.api.editorial.publicsite;

import fr.tlne.api.editorial.EditorialState;
import fr.tlne.api.editorial.markdown.EditorialMarkdown;
import fr.tlne.api.editorial.markdown.EditorialMarkdown.MentionTarget;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Lecture publique, sans compte. Ne lit QUE l'instantané publié (public_entry, public_type,
 * public_mention) : aucune donnée de travail (brouillon, modification non publiée) n'en sort.
 * Seuls les libellés des types natifs viennent de entry_type (non modifiables).
 */
@RestController
@RequestMapping("/api/public/universes/{universeId}")
public class PublicSiteController {

    public record TypeTile(String id, String label, boolean nativeType, int count) {}

    public record Portal(String id, String title, List<TypeTile> types) {}

    public record EntryCard(String id, String title, String excerpt) {}

    public record TypePage(String id, String label, boolean nativeType, List<EntryCard> entries) {}

    public record Backlink(String id, String title, String typeLabel) {}

    /** facts : dates publiques utiles (naissance, décès, début, fin), au format du contrat. */
    public record EntryPage(String id, String typeId, String typeLabel, String title, String html,
                            JsonNode facts, List<Backlink> backlinks) {}

    /** Libellé public d'un type : natif (fixe) ou copié à la publication. */
    private static final String TYPE_LABEL_SQL = """
        COALESCE((SELECT label FROM entry_type t WHERE t.universe_id = %1$s.universe_id AND t.id = %1$s.type_id AND t.native),
                 (SELECT label FROM public_type t WHERE t.universe_id = %1$s.universe_id AND t.id = %1$s.type_id))""";

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    public PublicSiteController(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public Portal portal(@PathVariable String universeId) {
        String title = universeTitle(universeId);
        // Types natifs toujours présents (même vides) ; types libres seulement s'ils ont des fiches publiées.
        List<TypeTile> types = jdbc.query("""
            SELECT t.id, t.label, true AS native, (SELECT count(*) FROM public_entry p
                   WHERE p.universe_id = t.universe_id AND p.type_id = t.id) AS n
            FROM entry_type t WHERE t.universe_id = ? AND t.native
            UNION ALL
            SELECT pt.id, pt.label, false, count(p.id)
            FROM public_type pt JOIN public_entry p ON p.universe_id = pt.universe_id AND p.type_id = pt.id
            WHERE pt.universe_id = ? AND pt.id NOT IN (%s)
            GROUP BY pt.id, pt.label
            """.formatted(nativeList()),
            (rs, i) -> new TypeTile(rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getInt(4)),
            universeId, universeId);
        List<TypeTile> ordered = new java.util.ArrayList<>(types);
        ordered.sort(java.util.Comparator.comparing((TypeTile t) -> !t.nativeType())
            .thenComparing(t -> t.nativeType() ? EditorialState.NATIVE_TYPES.indexOf(t.id()) : 0)
            .thenComparing(t -> t.label().toLowerCase()));
        return new Portal(universeId, title, ordered);
    }

    @GetMapping("/types/{typeId}")
    @Transactional(readOnly = true)
    public TypePage type(@PathVariable String universeId, @PathVariable String typeId) {
        universeTitle(universeId);
        boolean nativeType = EditorialState.NATIVE_TYPES.contains(typeId);
        List<String> labels = nativeType
            ? jdbc.queryForList("SELECT label FROM entry_type WHERE universe_id = ? AND id = ? AND native",
                String.class, universeId, typeId)
            : jdbc.queryForList("SELECT label FROM public_type WHERE universe_id = ? AND id = ?",
                String.class, universeId, typeId);
        List<EntryCard> entries = jdbc.query("""
            SELECT id, title, excerpt FROM public_entry WHERE universe_id = ? AND type_id = ?
            ORDER BY lower(title), id""",
            (rs, i) -> new EntryCard(rs.getString(1), rs.getString(2), rs.getString(3)), universeId, typeId);
        if (labels.isEmpty() || (!nativeType && entries.isEmpty())) throw notFound();
        return new TypePage(typeId, labels.getFirst(), nativeType, entries);
    }

    @GetMapping("/entries/{entryId}")
    @Transactional(readOnly = true)
    public EntryPage entry(@PathVariable String universeId, @PathVariable String entryId) {
        record Row(String id, String typeId, String typeLabel, String title, String body, String data) {}
        List<Row> rows = jdbc.query("""
            SELECT e.id, e.type_id, %s, e.title, e.body_markdown, e.data::text
            FROM public_entry e WHERE e.universe_id = ? AND e.id = ?""".formatted(TYPE_LABEL_SQL.formatted("e")),
            (rs, i) -> new Row(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getString(6)),
            universeId, entryId);
        if (rows.isEmpty()) throw notFound();
        Row row = rows.getFirst();

        // Cibles des mentions : seules les fiches publiées sont liées, avec leur titre public courant.
        Map<String, String> titles = new HashMap<>();
        jdbc.query("""
            SELECT p.id, p.title FROM public_mention m
            JOIN public_entry p ON p.universe_id = m.universe_id AND p.id = m.target_id
            WHERE m.universe_id = ? AND m.source_id = ?""",
            rs -> { titles.put(rs.getString(1), rs.getString(2)); }, universeId, entryId);
        String html = EditorialMarkdown.toHtml(row.body(), id -> Optional.ofNullable(titles.get(id))
            .map(title -> new MentionTarget("/fiches/" + id, title)));

        List<Backlink> backlinks = jdbc.query("""
            SELECT s.id, s.title, %s FROM public_mention m
            JOIN public_entry s ON s.universe_id = m.universe_id AND s.id = m.source_id
            WHERE m.universe_id = ? AND m.target_id = ? AND s.id <> m.target_id
            ORDER BY lower(s.title), s.id""".formatted(TYPE_LABEL_SQL.formatted("s")),
            (rs, i) -> new Backlink(rs.getString(1), rs.getString(2), rs.getString(3)), universeId, entryId);

        return new EntryPage(row.id(), row.typeId(), row.typeLabel(), row.title(), html,
            facts(row.typeId(), json.readTree(row.data())), backlinks);
    }

    /**
     * Seules des dates sont exposées : jamais d'identifiant de parent ou de piste, qui pourrait désigner
     * une fiche non publiée. Les dates des sous-frises (décalages relatifs) attendront la chronologie.
     */
    private JsonNode facts(String typeId, JsonNode data) {
        ObjectNode facts = json.createObjectNode();
        if ("character".equals(typeId)) {
            copyDate(data, facts, "birth");
            copyDate(data, facts, "death");
        } else if ("event".equals(typeId) && (data.get("parentId") == null || data.get("parentId").isNull())) {
            copyDate(data, facts, "start");
            copyDate(data, facts, "end");
        }
        return facts;
    }

    private static void copyDate(JsonNode data, ObjectNode facts, String field) {
        JsonNode date = data.get(field);
        if (date != null && !date.isNull()) facts.set(field, date);
    }

    private String universeTitle(String universeId) {
        List<String> titles = jdbc.queryForList("SELECT title FROM universe WHERE id = ?", String.class, universeId);
        if (titles.isEmpty()) throw notFound();
        return titles.getFirst();
    }

    private static String nativeList() {
        return String.join(", ", EditorialState.NATIVE_TYPES.stream().map(t -> "'" + t + "'").toList());
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
