package fr.tlne.api.editorial.exchange;

import fr.tlne.api.editorial.EditorialState.EntryRecord;
import fr.tlne.api.editorial.EditorialState.ParentageRecord;
import fr.tlne.api.editorial.EditorialState.StoryRecord;
import fr.tlne.api.editorial.EditorialState.TrackRecord;
import fr.tlne.api.editorial.EditorialState.TreeRecord;
import fr.tlne.api.editorial.EditorialState.TypeRecord;
import fr.tlne.api.editorial.EditorialState.UnionRecord;
import java.util.List;

/** Écritures à faire si le lot est valide : seulement ce qui change (créations, mises à jour, ajouts). */
record ImportPlan(
        ImportReport report,
        List<TypeRecord> types,
        List<EntryRecord> entries,
        List<TreeRecord> trees,
        List<TrackRecord> tracks,
        List<StoryRecord> stories,
        List<ParentageRecord> parentages,
        List<UnionRecord> unions) {

    static ImportPlan rejected(ImportReport report) {
        return new ImportPlan(report, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
    }

    boolean hasWrites() {
        return !(types.isEmpty() && entries.isEmpty() && trees.isEmpty() && tracks.isEmpty() && stories.isEmpty()
            && parentages.isEmpty() && unions.isEmpty());
    }
}
