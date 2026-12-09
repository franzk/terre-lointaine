package fr.tlne.api.editorial.publication;

import fr.tlne.api.editorial.EditorialRepository;
import fr.tlne.api.editorial.PublicSnapshotRepository;
import fr.tlne.api.editorial.markdown.EditorialMarkdown;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Publication : copie la version de travail d'une fiche dans l'instantané public, avec le libellé
 * de son type et ses mentions. Dépublier la retire de toutes les vues publiques.
 * Verrouille l'univers comme l'import et l'administration des récits : pas de croisement avec une suppression.
 * L'univers doit avoir été vérifié au préalable (UniverseAccess).
 */
@Service
public class PublicationService {

    private final EditorialRepository working;
    private final PublicSnapshotRepository snapshot;

    public PublicationService(EditorialRepository working, PublicSnapshotRepository snapshot) {
        this.working = working;
        this.snapshot = snapshot;
    }

    /** Publie une fiche ; faux si elle n'existe pas dans cet univers. */
    @Transactional
    public boolean publish(String universeId, String entryId) {
        working.lockRevision(universeId);
        return publishAll(universeId, List.of(entryId)) == 1;
    }

    /** Publie toutes les fiches en brouillon ou modifiées ; renvoie leur nombre. */
    @Transactional
    public int publishPending(String universeId) {
        working.lockRevision(universeId);
        int count = publishAll(universeId, working.entriesToPublish(universeId));
        snapshot.republishStories(universeId);
        return count;
    }

    /** Dépublie une fiche ; faux si elle n'existe pas dans cet univers. */
    @Transactional
    public boolean unpublish(String universeId, String entryId) {
        working.lockRevision(universeId);
        if (working.workingEntry(universeId, entryId).isEmpty()) return false;
        snapshot.unpublishEntry(universeId, entryId);
        return true;
    }

    private int publishAll(String universeId, List<String> ids) {
        int count = 0;
        for (String id : ids) {
            Optional<String[]> row = snapshot.lockWorkingEntry(universeId, id);
            if (row.isEmpty()) continue;
            String body = row.get()[1];
            // Pas de titre de fiche dans l'extrait : il pourrait être celui d'une fiche non publiée.
            snapshot.publishEntry(universeId, id, row.get()[0], EditorialMarkdown.excerpt(body, Map.of()),
                EditorialMarkdown.analyse(body).mentionTargets());
            count++;
        }
        return count;
    }
}
