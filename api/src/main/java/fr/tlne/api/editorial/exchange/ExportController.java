package fr.tlne.api.editorial.exchange;

import fr.tlne.api.auth.OwnerPrincipal;
import fr.tlne.api.editorial.EditorialRepository;
import fr.tlne.api.editorial.EditorialState;
import fr.tlne.api.universe.UniverseAccess;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Export de l'état de travail au format du contrat d'import, pour redonner à ChatGPT les identifiants
 * existants. Réimporter ce fichier ne change rien. Ce n'est pas la sauvegarde complète (ZIP, plus tard).
 */
@RestController
public class ExportController {

    private final UniverseAccess access;
    private final EditorialRepository repository;
    private final JsonMapper json;

    public ExportController(UniverseAccess access, EditorialRepository repository, JsonMapper json) {
        this.access = access;
        this.repository = repository;
        this.json = json;
    }

    @GetMapping("/api/admin/universes/{universeId}/export")
    @Transactional(readOnly = true)
    public ResponseEntity<String> export(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId) {
        access.requireOwned(owner, universeId);
        EditorialState state = repository.load(universeId);

        ObjectNode root = json.createObjectNode();
        root.put("schemaVersion", "1.1");
        root.put("universeId", universeId);
        ArrayNode types = root.putArray("types");
        state.customTypes.values().forEach(t -> types.addObject().put("id", t.id()).put("label", t.label()));
        ArrayNode entries = root.putArray("entries");
        state.entries.values().forEach(e -> {
            ObjectNode entry = entries.addObject();
            entry.put("id", e.id());
            entry.put("typeId", e.typeId());
            entry.put("title", e.title());
            entry.put("bodyMarkdown", e.bodyMarkdown());
            entry.putNull("coverMediaId");
            entry.set("data", e.data());
        });
        ArrayNode parentages = root.putArray("parentages");
        state.parentages.forEach(p -> parentages.addObject().put("parentId", p.parentId()).put("childId", p.childId()));
        ArrayNode unions = root.putArray("unions");
        state.unions.forEach(u -> unions.addObject().putArray("characterIds").add(u.firstId()).add(u.secondId()));
        ArrayNode trees = root.putArray("trees");
        state.trees.values().forEach(t -> {
            ObjectNode tree = trees.addObject().put("id", t.id()).put("title", t.title());
            ArrayNode members = tree.putArray("characterIds");
            t.characterIds().forEach(members::add);
        });
        ArrayNode tracks = root.putArray("tracks");
        state.tracks.values().forEach(t -> tracks.addObject()
            .put("id", t.id()).put("title", t.title()).put("parentEventId", t.parentEventId()).put("order", t.order()));
        ArrayNode stories = root.putArray("stories");
        state.stories.values().forEach(s -> stories.addObject().put("id", s.id()).put("title", s.title())
            .put("summary", s.summary()).put("entryId", s.entryId()).put("order", s.order()));

        return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_JSON)
            .header(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(universeId + "-travail.json").build().toString())
            .body(json.writerWithDefaultPrettyPrinter().writeValueAsString(root));
    }
}
