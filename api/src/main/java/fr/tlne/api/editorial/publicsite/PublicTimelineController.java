package fr.tlne.api.editorial.publicsite;

import fr.tlne.api.editorial.PublicSnapshotRepository;
import fr.tlne.api.editorial.PublicSnapshotRepository.PublicEntry;
import fr.tlne.api.editorial.PublicSnapshotRepository.StoryRow;
import fr.tlne.api.editorial.PublicSnapshotRepository.TimelineRow;
import fr.tlne.api.editorial.PublicSnapshotRepository.TrackRow;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Frises publiques. Ne lit que l'instantané publié : un événement n'apparaît que dans la frise de son
 * parent publié, une piste que si un événement publié de cette frise y est rattaché.
 * Frise racine : chronologie générale (inMainTimeline) ou frise d'un récit (?story=, storyIds).
 */
@RestController
@RequestMapping("/api/public/universes/{universeId}")
public class PublicTimelineController {

    /** unit : unité de l'axe (day pour une frise racine, childUnit du parent sinon). story : récit affiché, ou null. */
    public record Timeline(String parentId, String parentTitle, String upId, String unit, Story story,
                           List<Track> tracks, List<Event> events, List<Undated> undated) {}

    /** entryId : fiche publiée du récit, ou null. */
    public record Story(String id, String title, String summary, String entryId) {
        static Story of(StoryRow row) {
            return new Story(row.id(), row.title(), row.summary(), row.entryId());
        }
    }

    public record Track(String id, String title) {}

    /** start/end au format du contrat (value, approximate, label) ; trackId null = piste par défaut. */
    public record Event(String id, String title, String excerpt, JsonNode start, JsonNode end, String trackId, boolean hasChildren) {}

    public record Undated(String id, String title, String excerpt, boolean hasChildren) {}

    private final PublicSnapshotRepository snapshot;
    private final JsonMapper json;

    public PublicTimelineController(PublicSnapshotRepository snapshot, JsonMapper json) {
        this.snapshot = snapshot;
        this.json = json;
    }

    @GetMapping("/timeline")
    @Transactional(readOnly = true)
    public Timeline root(@PathVariable String universeId, @RequestParam(required = false) String story) {
        snapshot.universeTitle(universeId).orElseThrow(PublicTimelineController::notFound);
        if (story == null) {
            return timeline(snapshot.mainTimelineEvents(universeId), universeId, null, null, null, "day", null);
        }
        StoryRow row = snapshot.story(universeId, story).orElseThrow(PublicTimelineController::notFound);
        return timeline(snapshot.storyTimelineEvents(universeId, row.id()), universeId, null, null, null, "day",
            Story.of(row));
    }

    /** Récits publics de l'univers, pour choisir une frise. */
    @GetMapping("/stories")
    @Transactional(readOnly = true)
    public List<Story> stories(@PathVariable String universeId) {
        snapshot.universeTitle(universeId).orElseThrow(PublicTimelineController::notFound);
        return snapshot.stories(universeId).stream().map(Story::of).toList();
    }

    @GetMapping("/timeline/{eventId}")
    @Transactional(readOnly = true)
    public Timeline sub(@PathVariable String universeId, @PathVariable String eventId) {
        PublicEntry parent = snapshot.entry(universeId, eventId)
            .filter(e -> "event".equals(e.typeId())).orElseThrow(PublicTimelineController::notFound);
        JsonNode data = json.readTree(parent.dataJson());
        String unit = PublicDates.childUnit(data);
        // Remonter : seulement vers un grand-parent publié (sinon vers la frise principale).
        String upId = PublicDates.text(data, "parentId");
        if (upId != null && snapshot.entry(universeId, upId).filter(e -> "event".equals(e.typeId())).isEmpty()) {
            upId = null;
        }
        return timeline(snapshot.timelineEvents(universeId, parent.id()), universeId, parent.id(), parent.title(),
            upId, unit, null);
    }

    private Timeline timeline(List<TimelineRow> rows, String universeId, String parentId, String parentTitle,
                              String upId, String unit, Story story) {
        List<TrackRow> publicTracks = snapshot.timelineTracks(universeId, parentId);
        Set<String> trackIds = new HashSet<>();
        for (TrackRow t : publicTracks) trackIds.add(t.id());
        List<Event> events = new ArrayList<>();
        List<Undated> undated = new ArrayList<>();
        Set<String> usedTracks = new HashSet<>();
        for (TimelineRow row : rows) {
            JsonNode data = json.readTree(row.dataJson());
            JsonNode start = PublicDates.date(data, "start");
            if (start == null) {
                undated.add(new Undated(row.id(), row.title(), row.excerpt(), row.hasChildren()));
                continue;
            }
            String trackId = PublicDates.text(data, "trackId");
            if (trackId != null && !trackIds.contains(trackId)) trackId = null;
            if (trackId != null) usedTracks.add(trackId);
            events.add(new Event(row.id(), row.title(), row.excerpt(), start, PublicDates.date(data, "end"), trackId, row.hasChildren()));
        }
        List<Track> tracks = publicTracks.stream()
            .filter(t -> usedTracks.contains(t.id())).map(t -> new Track(t.id(), t.title())).toList();
        return new Timeline(parentId, parentTitle, upId, unit, story, tracks, events, undated);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
