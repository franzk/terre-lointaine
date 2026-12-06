package fr.tlne.api.editorial.exchange;

import fr.tlne.api.editorial.EditorialRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Import éditorial : lecture, schéma, règles sémantiques sur l'état projeté, puis écriture atomique.
 * L'import ne touche jamais à l'instantané public.
 */
@Service
public class ImportService {

    /** Taille maximale d'un lot (environ huit fois le plus gros lot prévu par le propriétaire). */
    public static final int MAX_BYTES = 5 * 1024 * 1024;
    static final int MAX_ENTRIES = 1000;
    static final int MAX_OTHER_ITEMS = 5000;

    /** Le lot a changé d'état entre l'aperçu et la confirmation : il faut un nouvel aperçu. */
    public static final class StaleRevisionException extends RuntimeException {
        StaleRevisionException() { super("L'état de travail a changé depuis l'aperçu."); }
    }

    private final EditorialRepository repository;
    private final ImportSchema schema;
    private final JsonMapper json;

    public ImportService(EditorialRepository repository, ImportSchema schema, JsonMapper json) {
        // Une clé en double dans un objet JSON est une erreur, pas « la dernière gagne ».
        this.json = json.rebuild().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
        this.repository = repository;
        this.schema = schema;
    }

    /** Aperçu sans écriture. L'univers doit avoir été vérifié (UniverseAccess). */
    @Transactional(readOnly = true)
    public ImportReport preview(String universeId, byte[] body) {
        long revision = repository.revision(universeId);
        return plan(universeId, body, revision).report();
    }

    /**
     * Applique le lot si l'état de travail est toujours celui de l'aperçu (révision attendue).
     * Le lot est entièrement revalidé sous verrou : tout ou rien.
     */
    @Transactional
    public ImportReport apply(String universeId, byte[] body, long expectedRevision) {
        long revision = repository.lockRevision(universeId);
        if (revision != expectedRevision) throw new StaleRevisionException();
        ImportPlan plan = plan(universeId, body, revision);
        if (!plan.report().valid()) return plan.report();
        if (plan.hasWrites()) {
            repository.upsertTypes(universeId, plan.types());
            repository.upsertEntries(universeId, plan.entries());
            repository.upsertTracks(universeId, plan.tracks());
            repository.upsertTrees(universeId, plan.trees());
            repository.addParentages(universeId, plan.parentages());
            repository.addUnions(universeId, plan.unions());
            repository.bumpRevision(universeId);
            revision++;
        }
        ImportReport r = plan.report();
        return new ImportReport(revision, true, true, r.types(), r.entries(), r.trees(), r.tracks(), r.parentages(),
            r.unions(), r.changes(), r.errors(), r.errorCount(), r.warnings());
    }

    private ImportPlan plan(String universeId, byte[] body, long revision) {
        JsonNode root;
        try {
            root = json.readTree(body);
        } catch (JacksonException e) {
            String where = e.getLocation() == null ? ""
                : " (ligne " + e.getLocation().getLineNr() + ", colonne " + e.getLocation().getColumnNr() + ")";
            return rejected(revision, new ImportIssue("$", null, "JSON illisible" + where + " : " + e.getOriginalMessage()));
        }
        if (root == null || root.isMissingNode()) {
            return rejected(revision, new ImportIssue("$", null, "Le fichier est vide."));
        }
        List<ImportIssue> sizeErrors = checkSizes(root);
        if (!sizeErrors.isEmpty()) return rejected(revision, sizeErrors);
        List<ImportIssue> schemaErrors = schema.validate(root);
        if (!schemaErrors.isEmpty()) return rejected(revision, schemaErrors);

        ImportBatch batch = ImportBatch.from(root);
        return ImportPlanner.plan(revision, universeId, repository.load(universeId),
            repository.publishedEntryIds(universeId), repository.entriesWithUnpublishedChanges(universeId), batch);
    }

    private static List<ImportIssue> checkSizes(JsonNode root) {
        List<ImportIssue> errors = new ArrayList<>();
        if (!root.isObject()) return errors;
        for (String collection : List.of("types", "entries", "parentages", "unions", "trees", "tracks", "maps")) {
            JsonNode array = root.get(collection);
            int max = "entries".equals(collection) ? MAX_ENTRIES : MAX_OTHER_ITEMS;
            if (array != null && array.isArray() && array.size() > max) {
                errors.add(new ImportIssue("$." + collection, null,
                    "Trop d'objets dans « " + collection + " » : " + array.size() + " (maximum " + max
                        + " par lot). Découper le lot."));
            }
        }
        return errors;
    }

    private static ImportPlan rejected(long revision, ImportIssue issue) {
        return rejected(revision, List.of(issue));
    }

    private static ImportPlan rejected(long revision, List<ImportIssue> issues) {
        return new ImportPlan(ImportReport.rejected(revision, issues), List.of(), List.of(), List.of(), List.of(),
            List.of(), List.of());
    }
}
