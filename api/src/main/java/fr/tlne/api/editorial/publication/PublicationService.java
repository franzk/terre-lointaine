package fr.tlne.api.editorial.publication;

import fr.tlne.api.editorial.EditorialRepository;
import fr.tlne.api.editorial.PublicSnapshotRepository;
import fr.tlne.api.editorial.markdown.EditorialMarkdown;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Publication : copie la version de travail d'une fiche dans l'instantané public, avec le libellé
 * de son type et ses mentions. Dépublier la retire de toutes les vues publiques.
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
        return publishAll(universeId, List.of(entryId)) >= 1;
    }

    /** Publie toutes les fiches en brouillon ou modifiées ; renvoie leur nombre. */
    @Transactional
    public int publishPending(String universeId) {
        return publishAll(universeId, working.entriesToPublish(universeId));
    }

    /** Dépublie une fiche ; faux si elle n'existe pas dans cet univers. */
    @Transactional
    public boolean unpublish(String universeId, String entryId) {
        if (working.workingEntry(universeId, entryId).isEmpty()) return false;
        snapshot.unpublishEntry(universeId, entryId);
        return true;
    }

    private int publishAll(String universeId, List<String> ids) {
        int count = 0;
        Deque<String> queue = new ArrayDeque<>(ids);
        Set<String> done = new HashSet<>();
        while (!queue.isEmpty()) {
            String id = queue.poll();
            if (!done.add(id)) continue;
            Optional<String[]> row = snapshot.lockWorkingEntry(universeId, id);
            if (row.isEmpty()) continue;
            Optional<String> unitBefore = snapshot.publishedChildUnit(universeId, id);
            String body = row.get()[1];
            // Pas de titre de fiche dans l'extrait : il pourrait être celui d'une fiche non publiée.
            snapshot.publishEntry(universeId, id, row.get()[0], EditorialMarkdown.excerpt(body, Map.of()),
                EditorialMarkdown.analyse(body).mentionTargets());
            // Les dates des enfants sont des décalages dans l'unité du parent : si elle change, les enfants
            // publiés sont republiés avec lui (l'import exige qu'ils aient été mis à jour dans la nouvelle unité).
            if (unitBefore.isPresent() && !unitBefore.equals(snapshot.publishedChildUnit(universeId, id))) {
                queue.addAll(snapshot.publishedChildren(universeId, id));
            }
            count++;
        }
        return count;
    }
}
