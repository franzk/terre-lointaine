package fr.tlne.api.editorial.story;

import fr.tlne.api.common.InvalidInputException;
import fr.tlne.api.editorial.ContractLimits;
import fr.tlne.api.editorial.EditorialRepository;
import fr.tlne.api.editorial.PublicSnapshotRepository;
import fr.tlne.api.editorial.StoryRepository;
import fr.tlne.api.editorial.StoryRepository.RootEvent;
import fr.tlne.api.editorial.StoryRepository.Story;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Récits de l'univers et rattachement des événements racines (état de travail : la frise publique change
 * à la publication). L'univers doit avoir été vérifié (UniverseAccess). Chaque écriture verrouille
 * l'univers, comme l'import et la publication, et avance sa révision (déclencheurs SQL).
 */
@Service
public class StoryService {

    /** Saisie d'un récit : remplace titre, résumé et fiche. L'ordre ne se règle que par import (création : à la fin). */
    public record StoryInput(String title, String summary, String entryId) {}

    public record EventTimelines(Boolean inMainTimeline, List<String> storyIds) {}

    private final StoryRepository stories;
    private final EditorialRepository working;
    private final PublicSnapshotRepository snapshot;

    public StoryService(StoryRepository stories, EditorialRepository working, PublicSnapshotRepository snapshot) {
        this.stories = stories;
        this.working = working;
        this.snapshot = snapshot;
    }

    @Transactional(readOnly = true)
    public List<Story> stories(String universeId) {
        return stories.stories(universeId);
    }

    @Transactional(readOnly = true)
    public List<RootEvent> rootEvents(String universeId) {
        return stories.rootEvents(universeId);
    }

    @Transactional
    public Story create(String universeId, StoryInput input) {
        working.lockRevision(universeId);
        String title = title(input.title());
        if (stories.stories(universeId).size() >= ContractLimits.MAX_STORIES_PER_UNIVERSE) {
            throw new InvalidInputException("Trop de récits (" + ContractLimits.MAX_STORIES_PER_UNIVERSE + " au plus par univers).");
        }
        String id = freeId(universeId, slug(title));
        int order = stories.nextPosition(universeId);
        stories.insert(universeId, id, title, summary(input.summary()), entry(universeId, input.entryId()), order);
        return stories.story(universeId, id).orElseThrow();
    }

    @Transactional
    public Story update(String universeId, String storyId, StoryInput input) {
        working.lockRevision(universeId);
        Story current = stories.story(universeId, storyId).orElseThrow(StoryService::notFound);
        String title = title(input.title());
        String summary = summary(input.summary());
        String entryId = entry(universeId, input.entryId());
        if (!(title.equals(current.title()) && Objects.equals(summary, current.summary())
                && Objects.equals(entryId, current.entryId()))) {
            stories.update(universeId, storyId, title, summary, entryId, current.order());
        }
        return stories.story(universeId, storyId).orElseThrow();
    }

    /** Supprime le récit partout, site compris : les fiches restent intactes. */
    @Transactional
    public void delete(String universeId, String storyId) {
        working.lockRevision(universeId);
        if (stories.story(universeId, storyId).isEmpty()) throw notFound();
        stories.delete(universeId, storyId);
        snapshot.removeStory(universeId, storyId);
    }

    /** Publie titre, résumé, fiche et ordre courants d'un récit déjà cité par un événement publié. */
    @Transactional
    public Story publish(String universeId, String storyId) {
        working.lockRevision(universeId);
        if (stories.story(universeId, storyId).isEmpty()) throw notFound();
        if (!snapshot.publishStory(universeId, storyId)) {
            throw new InvalidInputException("Aucun événement publié n'appartient à ce récit : publier d'abord un de ses événements.");
        }
        return stories.story(universeId, storyId).orElseThrow();
    }

    /** Présence d'un événement racine dans la chronologie générale et dans les récits (version de travail). */
    @Transactional
    public RootEvent setTimelines(String universeId, String eventId, EventTimelines input) {
        working.lockRevision(universeId);
        if (input.inMainTimeline() == null || input.storyIds() == null) {
            throw new InvalidInputException("Indiquer la chronologie générale et la liste des récits.");
        }
        if (input.storyIds().size() > ContractLimits.MAX_STORIES_PER_EVENT) throw new InvalidInputException("Trop de récits.");
        Set<String> wanted = new HashSet<>(input.storyIds());
        if (wanted.size() != input.storyIds().size() || wanted.contains(null)) {
            throw new InvalidInputException("Liste de récits invalide.");
        }
        RootEvent current = stories.rootEvent(universeId, eventId).orElseThrow(StoryService::notFound);
        Set<String> known = stories.existing(universeId, wanted);
        for (String id : wanted) {
            if (!known.contains(id)) throw new InvalidInputException("Récit inconnu : « " + id + " ».");
        }
        List<String> ordered = wanted.stream().sorted().toList();
        if (current.inMainTimeline() == input.inMainTimeline() && current.storyIds().equals(ordered)) return current;
        stories.setTimelines(universeId, eventId, input.inMainTimeline(), ordered);
        return new RootEvent(eventId, current.title(), current.startJson(), input.inMainTimeline(), ordered);
    }

    /** Récit ou événement racine inconnu dans cet univers (ou d'un autre propriétaire) : 404. */
    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    private static String title(String raw) {
        String title = raw == null ? "" : raw.strip();
        if (title.isEmpty()) throw new InvalidInputException("Le titre est vide.");
        if (title.length() > ContractLimits.MAX_TITLE) throw new InvalidInputException("Titre trop long (" + ContractLimits.MAX_TITLE + " caractères maximum).");
        if (title.indexOf('\0') >= 0) throw new InvalidInputException("Caractère interdit dans le titre.");
        return title;
    }

    private static String summary(String raw) {
        String summary = raw == null ? "" : raw.strip();
        if (summary.length() > ContractLimits.MAX_STORY_SUMMARY) {
            throw new InvalidInputException("Résumé trop long (" + ContractLimits.MAX_STORY_SUMMARY + " caractères maximum).");
        }
        if (summary.indexOf('\0') >= 0) throw new InvalidInputException("Caractère interdit dans le résumé.");
        return summary.isEmpty() ? null : summary;
    }

    private String entry(String universeId, String entryId) {
        if (entryId == null || entryId.isBlank()) return null;
        if (working.workingEntry(universeId, entryId).isEmpty()) {
            throw new InvalidInputException("Fiche inconnue : « " + entryId + " ».");
        }
        return entryId;
    }

    /** Identifiant stable tiré du titre à la création (« La Nuit du Serment » → la-nuit-du-serment). */
    static String slug(String title) {
        String ascii = Normalizer.normalize(title, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
            .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (ascii.length() > 100) ascii = ascii.substring(0, 100).replaceAll("-+$", "");
        return ascii.isEmpty() ? "recit" : ascii;
    }

    private String freeId(String universeId, String base) {
        Set<String> taken = stories.idsStartingWith(universeId, base);
        if (!taken.contains(base)) return base;
        for (int n = 2; ; n++) {
            if (!taken.contains(base + "-" + n)) return base + "-" + n;
        }
    }
}
