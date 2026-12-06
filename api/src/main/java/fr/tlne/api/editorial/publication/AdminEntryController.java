package fr.tlne.api.editorial.publication;

import fr.tlne.api.auth.OwnerPrincipal;
import fr.tlne.api.editorial.EditorialRepository;
import fr.tlne.api.editorial.EditorialRepository.EntrySummary;
import fr.tlne.api.editorial.EditorialRepository.PublicationState;
import fr.tlne.api.editorial.EditorialRepository.TypeSummary;
import fr.tlne.api.editorial.EditorialRepository.WorkingEntry;
import fr.tlne.api.editorial.FrontRoutes;
import fr.tlne.api.editorial.markdown.EditorialMarkdown;
import fr.tlne.api.editorial.markdown.EditorialMarkdown.MentionTarget;
import fr.tlne.api.universe.UniverseAccess;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Fiches vues de l'administration : liste, aperçu privé de la version de travail, publication. */
@RestController
@RequestMapping("/api/admin/universes/{universeId}")
public class AdminEntryController {

    public record EntryList(List<TypeSummary> types, List<EntrySummary> entries) {}

    public record EntryPreview(String id, String typeId, String typeLabel, String title, PublicationState state,
                               String html) {}

    public record PublishResult(int published) {}

    private final UniverseAccess access;
    private final PublicationService publication;
    private final EditorialRepository working;

    public AdminEntryController(UniverseAccess access, PublicationService publication, EditorialRepository working) {
        this.access = access;
        this.publication = publication;
        this.working = working;
    }

    @GetMapping("/entries")
    @Transactional(readOnly = true)
    public EntryList list(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId) {
        access.requireOwned(owner, universeId);
        return new EntryList(working.types(universeId), working.entrySummaries(universeId));
    }

    @GetMapping("/entries/{entryId}")
    @Transactional(readOnly = true)
    public EntryPreview preview(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId,
                                @PathVariable String entryId) {
        access.requireOwned(owner, universeId);
        WorkingEntry entry = working.workingEntry(universeId, entryId).orElseThrow(AdminEntryController::notFound);
        // Aperçu privé : les mentions mènent aux aperçus des autres fiches de travail.
        Map<String, String> titles = working.workingTitles(universeId);
        String html = EditorialMarkdown.toHtml(entry.bodyMarkdown(), id -> Optional.ofNullable(titles.get(id))
            .map(title -> new MentionTarget(FrontRoutes.adminEntry(id), title)));
        return new EntryPreview(entry.id(), entry.typeId(), entry.typeLabel(), entry.title(), entry.state(), html);
    }

    @PostMapping("/entries/{entryId}/publish")
    public void publish(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId,
                        @PathVariable String entryId) {
        access.requireOwned(owner, universeId);
        if (!publication.publish(universeId, entryId)) throw notFound();
    }

    @PostMapping("/entries/{entryId}/unpublish")
    public void unpublish(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId,
                          @PathVariable String entryId) {
        access.requireOwned(owner, universeId);
        if (!publication.unpublish(universeId, entryId)) throw notFound();
    }

    @PostMapping("/publish-all")
    public PublishResult publishAll(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId) {
        access.requireOwned(owner, universeId);
        return new PublishResult(publication.publishPending(universeId));
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
