package fr.tlne.api.editorial.publication;

import fr.tlne.api.auth.OwnerPrincipal;
import fr.tlne.api.editorial.markdown.EditorialMarkdown;
import fr.tlne.api.editorial.markdown.EditorialMarkdown.MentionTarget;
import fr.tlne.api.universe.UniverseAccess;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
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

    public record TypeSummary(String id, String label, boolean nativeType) {}

    public record EntrySummary(String id, String typeId, String title, PublicationService.State state, Instant updatedAt) {}

    public record EntryList(List<TypeSummary> types, List<EntrySummary> entries) {}

    public record EntryPreview(String id, String typeId, String typeLabel, String title,
                               PublicationService.State state, String html) {}

    public record PublishResult(int published) {}

    private final UniverseAccess access;
    private final PublicationService publication;
    private final JdbcTemplate jdbc;

    public AdminEntryController(UniverseAccess access, PublicationService publication, JdbcTemplate jdbc) {
        this.access = access;
        this.publication = publication;
        this.jdbc = jdbc;
    }

    @GetMapping("/entries")
    @Transactional(readOnly = true)
    public EntryList list(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId) {
        access.requireOwned(owner, universeId);
        List<TypeSummary> types = jdbc.query(
            "SELECT id, label, native FROM entry_type WHERE universe_id = ? ORDER BY NOT native, label, id",
            (rs, i) -> new TypeSummary(rs.getString(1), rs.getString(2), rs.getBoolean(3)), universeId);
        List<EntrySummary> entries = jdbc.query("""
            SELECT e.id, e.type_id, e.title, %s AS state, e.updated_at
            FROM entry e LEFT JOIN public_entry p ON p.universe_id = e.universe_id AND p.id = e.id
            WHERE e.universe_id = ?
            ORDER BY lower(e.title), e.id""".formatted(PublicationService.STATE_SQL),
            (rs, i) -> new EntrySummary(rs.getString(1), rs.getString(2), rs.getString(3),
                PublicationService.State.valueOf(rs.getString(4)), rs.getTimestamp(5).toInstant()),
            universeId);
        return new EntryList(types, entries);
    }

    @GetMapping("/entries/{entryId}")
    @Transactional(readOnly = true)
    public EntryPreview preview(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId,
                                @PathVariable String entryId) {
        access.requireOwned(owner, universeId);
        List<EntryPreview> found = jdbc.query("""
            SELECT e.id, e.type_id, t.label, e.title, %s AS state, e.body_markdown
            FROM entry e
            JOIN entry_type t ON t.universe_id = e.universe_id AND t.id = e.type_id
            LEFT JOIN public_entry p ON p.universe_id = e.universe_id AND p.id = e.id
            WHERE e.universe_id = ? AND e.id = ?""".formatted(PublicationService.STATE_SQL),
            (rs, i) -> new EntryPreview(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                PublicationService.State.valueOf(rs.getString(5)), rs.getString(6)),
            universeId, entryId);
        if (found.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        EntryPreview entry = found.getFirst();
        // Aperçu privé : les mentions mènent aux aperçus des autres fiches de travail.
        Map<String, String> titles = new HashMap<>();
        jdbc.query("SELECT id, title FROM entry WHERE universe_id = ?",
            rs -> { titles.put(rs.getString(1), rs.getString(2)); }, universeId);
        String html = EditorialMarkdown.toHtml(entry.html(), id -> Optional.ofNullable(titles.get(id))
            .map(title -> new MentionTarget("/admin/fiches/" + id, title)));
        return new EntryPreview(entry.id(), entry.typeId(), entry.typeLabel(), entry.title(), entry.state(), html);
    }

    @PostMapping("/entries/{entryId}/publish")
    public void publish(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId,
                        @PathVariable String entryId) {
        access.requireOwned(owner, universeId);
        if (!publication.publish(universeId, entryId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    @PostMapping("/entries/{entryId}/unpublish")
    public void unpublish(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId,
                          @PathVariable String entryId) {
        access.requireOwned(owner, universeId);
        if (!publication.unpublish(universeId, entryId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    @PostMapping("/publish-all")
    public PublishResult publishAll(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId) {
        access.requireOwned(owner, universeId);
        return new PublishResult(publication.publishPending(universeId));
    }
}
