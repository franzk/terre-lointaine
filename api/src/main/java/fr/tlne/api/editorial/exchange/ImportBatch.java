package fr.tlne.api.editorial.exchange;

import fr.tlne.api.editorial.EditorialState.EntryRecord;
import fr.tlne.api.editorial.ContractTime;
import fr.tlne.api.editorial.EditorialState.ParentageRecord;
import fr.tlne.api.editorial.EditorialState.StoryRecord;
import fr.tlne.api.editorial.EditorialState.TrackRecord;
import fr.tlne.api.editorial.EditorialState.TreeRecord;
import fr.tlne.api.editorial.EditorialState.TypeRecord;
import fr.tlne.api.editorial.EditorialState.UnionRecord;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Lot d'import lu APRÈS validation par le schéma (la structure est donc garantie).
 * Chaque objet garde son chemin JSON pour les messages d'erreur. Un lot 1.0 (dates absolues en années)
 * est converti ici dans les termes 1.1 (jours entiers) : le reste du traitement ne connaît que 1.1.
 */
record ImportBatch(
        String universeId,
        List<Item<TypeRecord>> types,
        List<Item<EntryRecord>> entries,
        List<Item<String>> entryCovers,
        List<Item<ParentageRecord>> parentages,
        List<Item<UnionRecord>> unions,
        List<Item<TreeRecord>> trees,
        List<Item<TrackRecord>> tracks,
        List<Item<StoryRecord>> stories,
        int mapCount,
        List<Item<String>> ignoredMarkers) {

    record Item<T>(String path, T value) {}

    static ImportBatch from(JsonNode root) {
        boolean years = "1.0".equals(text(root, "schemaVersion"));
        List<Item<TypeRecord>> types = new ArrayList<>();
        each(root, "types", (path, n) -> types.add(new Item<>(path, new TypeRecord(text(n, "id"), text(n, "label")))));

        List<Item<EntryRecord>> entries = new ArrayList<>();
        List<Item<String>> covers = new ArrayList<>();
        List<Item<String>> ignoredMarkers = new ArrayList<>();
        each(root, "entries", (path, n) -> {
            JsonNode data = n.get("data");
            JsonNode marker = data.get("marker");
            if ("place".equals(text(n, "typeId")) && marker != null && !marker.isNull()) {
                // Pas encore de cartes : le marqueur est ignoré (lieu enregistré sans position).
                ObjectNode copy = (ObjectNode) data.deepCopy();
                copy.putNull("marker");
                data = copy;
                ignoredMarkers.add(new Item<>(path + ".data.marker", text(n, "id")));
            }
            if (years) data = yearsToDays(text(n, "typeId"), data);
            entries.add(new Item<>(path, new EntryRecord(text(n, "id"), text(n, "typeId"), text(n, "title"),
                text(n, "bodyMarkdown"), data)));
            covers.add(new Item<>(path + ".coverMediaId", text(n, "coverMediaId")));
        });

        List<Item<ParentageRecord>> parentages = new ArrayList<>();
        each(root, "parentages", (path, n) ->
            parentages.add(new Item<>(path, new ParentageRecord(text(n, "parentId"), text(n, "childId")))));

        List<Item<UnionRecord>> unions = new ArrayList<>();
        each(root, "unions", (path, n) -> {
            JsonNode ids = n.get("characterIds");
            unions.add(new Item<>(path, UnionRecord.of(ids.get(0).asString(), ids.get(1).asString())));
        });

        List<Item<TreeRecord>> trees = new ArrayList<>();
        each(root, "trees", (path, n) -> {
            List<String> members = new ArrayList<>();
            n.get("characterIds").forEach(id -> members.add(id.asString()));
            trees.add(new Item<>(path, new TreeRecord(text(n, "id"), text(n, "title"), List.copyOf(members))));
        });

        List<Item<TrackRecord>> tracks = new ArrayList<>();
        each(root, "tracks", (path, n) -> tracks.add(new Item<>(path,
            new TrackRecord(text(n, "id"), text(n, "title"), text(n, "parentEventId"), n.get("order").asInt()))));

        List<Item<StoryRecord>> stories = new ArrayList<>();
        each(root, "stories", (path, n) -> stories.add(new Item<>(path, new StoryRecord(text(n, "id"),
            text(n, "title").strip(), blankToNull(text(n, "summary")), text(n, "entryId"), n.get("order").asInt()))));

        JsonNode maps = root.get("maps");
        return new ImportBatch(text(root, "universeId"), types, entries, covers, parentages, unions, trees, tracks,
            stories, maps == null ? 0 : maps.size(), ignoredMarkers);
    }

    boolean isEmpty() {
        return types.isEmpty() && entries.isEmpty() && parentages.isEmpty() && unions.isEmpty()
            && trees.isEmpty() && tracks.isEmpty() && stories.isEmpty() && mapCount == 0;
    }

    /**
     * Contrat 1.0 : les dates absolues (naissance, décès, événement de la frise principale) sont des années.
     * Elles deviennent le premier jour de l'année, précision « year ». Les décalages des sous-frises restent.
     */
    private static JsonNode yearsToDays(String typeId, JsonNode data) {
        List<String> fields = "character".equals(typeId) ? List.of("birth", "death")
            : "event".equals(typeId) && text(data, "parentId") == null ? List.of("start", "end") : List.of();
        if (fields.isEmpty()) return data;
        ObjectNode copy = (ObjectNode) data.deepCopy();
        for (String field : fields) {
            JsonNode date = copy.get(field);
            if (date == null || !date.isObject()) continue;
            ObjectNode converted = (ObjectNode) date;
            long days = Math.multiplyExact(date.get("value").asLong(), ContractTime.DAYS_PER_YEAR);
            // Même nœud que la lecture d'un JSON (entier ou long) : la comparaison avec l'état existant reste exacte.
            if (days == (int) days) converted.put("value", (int) days);
            else converted.put("value", days);
            converted.put("precision", "year");
        }
        return copy;
    }

    private interface ItemReader {
        void read(String path, JsonNode node);
    }

    private static void each(JsonNode root, String collection, ItemReader reader) {
        JsonNode array = root.get(collection);
        if (array == null) return;
        for (int i = 0; i < array.size(); i++) reader.read("$." + collection + "[" + i + "]", array.get(i));
    }

    /** Résumé vide = pas de résumé, comme dans l'administration (qui retire aussi les espaces du titre). */
    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    /** Valeur texte d'un champ, ou null s'il est absent ou vaut null. */
    static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }
}
