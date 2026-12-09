package fr.tlne.api.editorial.story;

import fr.tlne.api.auth.OwnerPrincipal;
import fr.tlne.api.common.AdminApi;
import fr.tlne.api.editorial.StoryRepository.RootEvent;
import fr.tlne.api.editorial.StoryRepository.Story;
import fr.tlne.api.editorial.story.StoryService.EventTimelines;
import fr.tlne.api.editorial.story.StoryService.StoryInput;
import fr.tlne.api.universe.UniverseAccess;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Administration des récits et de la présence des événements racines dans les chronologies. */
@RestController
@AdminApi
@RequestMapping("/api/admin/universes/{universeId}")
public class StoryAdminController {

    /** start : date du contrat, ou null. */
    public record AdminEvent(String id, String title, JsonNode start, boolean inMainTimeline, List<String> storyIds) {}

    public record StoryBoard(List<Story> stories, List<AdminEvent> events) {}

    private final UniverseAccess access;
    private final StoryService stories;
    private final JsonMapper json;

    public StoryAdminController(UniverseAccess access, StoryService stories, JsonMapper json) {
        this.access = access;
        this.stories = stories;
        this.json = json;
    }

    @GetMapping("/stories")
    public StoryBoard board(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId) {
        access.requireOwned(owner, universeId);
        return new StoryBoard(stories.stories(universeId),
            stories.rootEvents(universeId).stream().map(this::adminEvent).toList());
    }

    @PostMapping("/stories")
    public Story create(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId,
                        @RequestBody StoryInput input) {
        access.requireOwned(owner, universeId);
        return stories.create(universeId, input);
    }

    @PutMapping("/stories/{storyId}")
    public Story update(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId,
                        @PathVariable String storyId, @RequestBody StoryInput input) {
        access.requireOwned(owner, universeId);
        return stories.update(universeId, storyId, input);
    }

    @DeleteMapping("/stories/{storyId}")
    public void delete(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId,
                       @PathVariable String storyId) {
        access.requireOwned(owner, universeId);
        stories.delete(universeId, storyId);
    }

    @PostMapping("/stories/{storyId}/publish")
    public Story publish(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId,
                         @PathVariable String storyId) {
        access.requireOwned(owner, universeId);
        return stories.publish(universeId, storyId);
    }

    @PutMapping("/events/{eventId}/timelines")
    public AdminEvent setTimelines(@AuthenticationPrincipal OwnerPrincipal owner, @PathVariable String universeId,
                                   @PathVariable String eventId, @RequestBody EventTimelines input) {
        access.requireOwned(owner, universeId);
        return adminEvent(stories.setTimelines(universeId, eventId, input));
    }

    private AdminEvent adminEvent(RootEvent e) {
        return new AdminEvent(e.id(), e.title(), e.startJson() == null ? null : json.readTree(e.startJson()),
            e.inMainTimeline(), e.storyIds());
    }
}
