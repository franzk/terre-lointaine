package fr.tlne.api.editorial.publicsite;

import fr.tlne.api.editorial.EditorialState;
import fr.tlne.api.editorial.FrontRoutes;
import fr.tlne.api.editorial.PublicSnapshotRepository;
import fr.tlne.api.editorial.PublicSnapshotRepository.Backlink;
import fr.tlne.api.editorial.PublicSnapshotRepository.EntryCard;
import fr.tlne.api.editorial.PublicSnapshotRepository.PublicEntry;
import fr.tlne.api.editorial.PublicSnapshotRepository.TypeTile;
import fr.tlne.api.editorial.markdown.EditorialMarkdown;
import fr.tlne.api.editorial.markdown.EditorialMarkdown.MentionTarget;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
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
 * Lecture publique, sans compte. Ne lit QUE l'instantané publié (PublicSnapshotRepository) :
 * aucune donnée de travail (brouillon, modification non publiée) n'en sort.
 */
@RestController
@RequestMapping("/api/public/universes/{universeId}")
public class PublicSiteController {

    public record Portal(String id, String title, List<TypeTile> types) {}

    public record TypePage(String id, String label, boolean nativeType, List<EntryCard> entries) {}

    /**
     * facts : dates publiques utiles (naissance, décès, début, fin), au format du contrat.
     * timeline : place d'un événement dans les frises publiques (null s'il n'y figure pas).
     */
    public record EntryPage(String id, String typeId, String typeLabel, String title, String html,
                            JsonNode facts, TimelinePlace timeline, List<Backlink> backlinks) {}

    /** parentId : événement publié dont la sous-frise le contient, null pour la frise principale. */
    public record TimelinePlace(String parentId) {}

    private static final Comparator<TypeTile> PORTAL_ORDER = Comparator
        .comparing((TypeTile t) -> !t.nativeType())
        .thenComparing(t -> t.nativeType() ? EditorialState.NATIVE_TYPES.indexOf(t.id()) : 0)
        .thenComparing(t -> t.label().toLowerCase());

    private final PublicSnapshotRepository snapshot;
    private final JsonMapper json;

    public PublicSiteController(PublicSnapshotRepository snapshot, JsonMapper json) {
        this.snapshot = snapshot;
        this.json = json;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public Portal portal(@PathVariable String universeId) {
        String title = snapshot.universeTitle(universeId).orElseThrow(PublicSiteController::notFound);
        List<TypeTile> types = new ArrayList<>(snapshot.typeTiles(universeId));
        types.sort(PORTAL_ORDER);
        return new Portal(universeId, title, types);
    }

    @GetMapping("/types/{typeId}")
    @Transactional(readOnly = true)
    public TypePage type(@PathVariable String universeId, @PathVariable String typeId) {
        TypeTile type = snapshot.typeTile(universeId, typeId).orElseThrow(PublicSiteController::notFound);
        return new TypePage(type.id(), type.label(), type.nativeType(), snapshot.entryCards(universeId, typeId));
    }

    @GetMapping("/entries/{entryId}")
    @Transactional(readOnly = true)
    public EntryPage entry(@PathVariable String universeId, @PathVariable String entryId) {
        PublicEntry entry = snapshot.entry(universeId, entryId).orElseThrow(PublicSiteController::notFound);
        // Cibles des mentions : seules les fiches publiées sont liées, avec leur titre public courant.
        Map<String, String> titles = snapshot.mentionedTitles(universeId, entryId);
        String html = EditorialMarkdown.toHtml(entry.bodyMarkdown(), id -> Optional.ofNullable(titles.get(id))
            .map(title -> new MentionTarget(FrontRoutes.publicEntry(id), title)));
        JsonNode data = json.readTree(entry.dataJson());
        return new EntryPage(entry.id(), entry.typeId(), entry.typeLabel(), entry.title(), html,
            facts(entry.typeId(), data), timelinePlace(universeId, entry.typeId(), data),
            snapshot.backlinks(universeId, entryId));
    }

    /**
     * Seules des dates sont exposées : jamais d'identifiant de parent ou de piste, qui pourrait désigner
     * une fiche non publiée. Les dates d'un sous-événement (décalages relatifs) se lisent dans sa frise.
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
        ObjectNode date = PublicDates.date(data, field);
        if (date != null) facts.set(field, date);
    }

    /** Daté et rattaché à la frise principale ou à un parent publié ; sinon absent des frises. */
    private TimelinePlace timelinePlace(String universeId, String typeId, JsonNode data) {
        if (!"event".equals(typeId) || PublicDates.date(data, "start") == null) return null;
        String parentId = PublicDates.text(data, "parentId");
        if (parentId == null) return new TimelinePlace(null);
        return snapshot.entry(universeId, parentId).filter(p -> "event".equals(p.typeId()))
            .map(p -> new TimelinePlace(p.id())).orElse(null);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
