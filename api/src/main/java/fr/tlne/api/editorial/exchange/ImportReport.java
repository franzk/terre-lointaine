package fr.tlne.api.editorial.exchange;

import java.util.List;

/**
 * Résultat d'un aperçu ou d'un import. revision est la révision de l'état de travail sur laquelle
 * l'aperçu a été calculé : la confirmation la renvoie et est refusée si l'état a changé entre-temps.
 */
public record ImportReport(
        long revision,
        boolean valid,
        boolean applied,
        Counts types,
        Counts entries,
        Counts trees,
        Counts tracks,
        Counts stories,
        RelationCounts parentages,
        RelationCounts unions,
        List<Change> changes,
        List<ImportIssue> errors,
        int errorCount,
        List<ImportIssue> warnings) {

    /** Au-delà, l'aperçu tronque la liste des erreurs (errorCount garde le total). */
    static final int MAX_LISTED_ERRORS = 200;

    public record Counts(int created, int updated, int unchanged) {
        static final Counts NONE = new Counts(0, 0, 0);
    }

    public record RelationCounts(int added, int existing) {
        static final RelationCounts NONE = new RelationCounts(0, 0);
    }

    public enum Kind { CREATED, UPDATED }

    /** Objet créé ou modifié (les objets identiques ne sont que comptés). */
    public record Change(String collection, String id, String title, Kind kind) {}

    /** Le même rapport, une fois le lot enregistré (révision après écriture). */
    ImportReport asApplied(long newRevision) {
        return new ImportReport(newRevision, true, true, types, entries, trees, tracks, stories, parentages, unions, changes,
            errors, errorCount, warnings);
    }

    static ImportReport rejected(long revision, List<ImportIssue> errors) {
        return new ImportReport(revision, false, false, Counts.NONE, Counts.NONE, Counts.NONE, Counts.NONE, Counts.NONE,
            RelationCounts.NONE, RelationCounts.NONE, List.of(),
            errors.stream().limit(MAX_LISTED_ERRORS).toList(), errors.size(), List.of());
    }
}
