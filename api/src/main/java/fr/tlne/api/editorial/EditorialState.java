package fr.tlne.api.editorial;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * État de travail d'un univers, dans les termes du contrat JSON. Sert à la validation de l'import
 * (état projeté = état existant + lot) et à l'export de travail.
 */
public final class EditorialState {

    /** Types natifs réservés : ils existent dès la création de l'univers. */
    public static final List<String> NATIVE_TYPES = List.of("character", "event", "place", "people", "principle");

    public record TypeRecord(String id, String label) {}

    /** data est l'objet strict du contrat (vide pour peuples, principes et types libres). */
    public record EntryRecord(String id, String typeId, String title, String bodyMarkdown, JsonNode data) {}

    public record ParentageRecord(String parentId, String childId) {}

    /** Union symétrique, toujours rangée : firstId < secondId. */
    public record UnionRecord(String firstId, String secondId) {
        public static UnionRecord of(String a, String b) {
            return a.compareTo(b) < 0 ? new UnionRecord(a, b) : new UnionRecord(b, a);
        }
    }

    public record TreeRecord(String id, String title, List<String> characterIds) {}

    public record TrackRecord(String id, String title, String parentEventId, int order) {}

    /** Récit : sa frise regroupe les événements racines qui le citent (data.storyIds). entryId : fiche facultative. */
    public record StoryRecord(String id, String title, String summary, String entryId, int order) {}

    public final Map<String, TypeRecord> customTypes = new LinkedHashMap<>();
    public final Map<String, EntryRecord> entries = new LinkedHashMap<>();
    public final Set<ParentageRecord> parentages = new LinkedHashSet<>();
    public final Set<UnionRecord> unions = new LinkedHashSet<>();
    public final Map<String, TreeRecord> trees = new LinkedHashMap<>();
    public final Map<String, TrackRecord> tracks = new LinkedHashMap<>();
    public final Map<String, StoryRecord> stories = new LinkedHashMap<>();

    public EditorialState copy() {
        EditorialState copy = new EditorialState();
        copy.customTypes.putAll(customTypes);
        copy.entries.putAll(entries);
        copy.parentages.addAll(parentages);
        copy.unions.addAll(unions);
        copy.trees.putAll(trees);
        copy.tracks.putAll(tracks);
        copy.stories.putAll(stories);
        return copy;
    }

    public boolean typeExists(String typeId) {
        return NATIVE_TYPES.contains(typeId) || customTypes.containsKey(typeId);
    }

    public boolean isOfType(String entryId, String typeId) {
        EntryRecord entry = entries.get(entryId);
        return entry != null && entry.typeId().equals(typeId);
    }
}
