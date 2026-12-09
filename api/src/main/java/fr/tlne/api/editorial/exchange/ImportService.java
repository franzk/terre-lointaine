package fr.tlne.api.editorial.exchange;

import fr.tlne.api.editorial.EditorialRepository;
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
            repository.upsertStories(universeId, plan.stories());
            repository.upsertTrees(universeId, plan.trees());
            repository.addParentages(universeId, plan.parentages());
            repository.addUnions(universeId, plan.unions());
        }
        // Les écritures ont avancé la révision (déclencheurs SQL) : le front la reprend pour un lot suivant.
        return plan.report().asApplied(repository.revision(universeId));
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
        List<ImportIssue> sizeErrors = ImportLimits.check(root);
        if (!sizeErrors.isEmpty()) return rejected(revision, sizeErrors);
        List<ImportIssue> schemaErrors = schema.validate(root);
        if (!schemaErrors.isEmpty()) return rejected(revision, schemaErrors);

        ImportBatch batch = ImportBatch.from(root);
        return ImportPlanner.plan(revision, universeId, repository.load(universeId),
            repository.publishedEntryIds(universeId), repository.entriesWithUnpublishedChanges(universeId), batch);
    }

    private static ImportPlan rejected(long revision, ImportIssue issue) {
        return rejected(revision, List.of(issue));
    }

    private static ImportPlan rejected(long revision, List<ImportIssue> issues) {
        return ImportPlan.rejected(ImportReport.rejected(revision, issues));
    }
}
