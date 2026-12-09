package fr.tlne.api.editorial.exchange;

import fr.tlne.api.editorial.ContractLimits;
import fr.tlne.api.editorial.ContractTime;
import fr.tlne.api.editorial.EditorialState;
import fr.tlne.api.editorial.EditorialState.EntryRecord;
import fr.tlne.api.editorial.EditorialState.ParentageRecord;
import fr.tlne.api.editorial.EditorialState.StoryRecord;
import fr.tlne.api.editorial.EditorialState.TrackRecord;
import fr.tlne.api.editorial.EditorialState.TreeRecord;
import fr.tlne.api.editorial.EditorialState.TypeRecord;
import fr.tlne.api.editorial.EditorialState.UnionRecord;
import fr.tlne.api.editorial.exchange.ImportBatch.Item;
import fr.tlne.api.editorial.exchange.ImportReport.Change;
import fr.tlne.api.editorial.exchange.ImportReport.Counts;
import fr.tlne.api.editorial.exchange.ImportReport.Kind;
import fr.tlne.api.editorial.exchange.ImportReport.RelationCounts;
import fr.tlne.api.editorial.markdown.EditorialMarkdown;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Règles sémantiques du contrat (CONTRAT-JSON.md) appliquées à l'état projeté (existant + lot).
 * Pur calcul, sans base de données : l'appelant fournit l'état de travail et les fiches publiées.
 *
 * <p>Les contrôles par objet (titre, contenu, illustration) portent sur les objets du lot ; les contrôles
 * de cohérence (références, cycles, pistes, dates des sous-frises) portent sur tout l'état final.
 */
final class ImportPlanner {

    private static final Map<String, String> UNIT_LABELS =
        Map.of("year", "années", "day", "jours", "hour", "heures", "minute", "minutes");

    private final EditorialState existing;
    private final EditorialState projected;
    private final Set<String> published;
    private final Set<String> unpublishedChanges;
    private final ImportBatch batch;
    /** Fiches du lot, complétées des valeurs par défaut des récits (withTimelineDefaults). */
    private List<Item<EntryRecord>> entries = List.of();
    /** Erreurs listées (au plus MAX_LISTED_ERRORS) et nombre total : un lot aberrant n'épuise pas la mémoire. */
    private final List<ImportIssue> errors = new ArrayList<>();
    private int errorCount;
    private final List<ImportIssue> warnings = new ArrayList<>();
    /** Chemin dans le lot de chaque fiche, piste, etc. fournie. */
    private final Map<String, String> entryPaths = new HashMap<>();
    private final Map<String, String> trackPaths = new HashMap<>();
    private final Map<String, String> storyPaths = new HashMap<>();

    private ImportPlanner(EditorialState existing, Set<String> published, Set<String> unpublishedChanges,
                          ImportBatch batch) {
        this.existing = existing;
        this.projected = existing.copy();
        this.published = published;
        this.unpublishedChanges = unpublishedChanges;
        this.batch = batch;
    }

    static ImportPlan plan(long revision, String universeId, EditorialState existing, Set<String> published,
                           Set<String> unpublishedChanges, ImportBatch batch) {
        return new ImportPlanner(existing, published, unpublishedChanges, batch).run(revision, universeId);
    }

    private ImportPlan run(long revision, String universeId) {
        if (!universeId.equals(batch.universeId())) {
            // Lot d'un autre univers : on s'arrête là, sans rien comparer à l'état de travail.
            error("$.universeId", batch.universeId(),
                "Le lot vise l'univers « " + batch.universeId() + " », pas « " + universeId + " ».");
            return ImportPlan.rejected(ImportReport.rejected(revision, errors));
        }
        if (batch.isEmpty()) error("$", null, "Le lot ne contient aucun objet à importer.");
        if (batch.mapCount() > 0) {
            warning("$.maps", null, "Cartes ignorées (" + batch.mapCount()
                + ") : elles seront prises en charge avec les images.");
        }

        checkDuplicates("types", batch.types(), TypeRecord::id);
        checkDuplicates("entries", batch.entries(), EntryRecord::id);
        checkDuplicates("trees", batch.trees(), TreeRecord::id);
        checkDuplicates("tracks", batch.tracks(), TrackRecord::id);
        checkDuplicates("stories", batch.stories(), StoryRecord::id);

        // Projection : le lot remplace intégralement les objets fournis, le reste est inchangé.
        for (Item<TypeRecord> t : batch.types()) {
            if (EditorialState.NATIVE_TYPES.contains(t.value().id())) {
                error(t.path() + ".id", t.value().id(), "Type natif réservé : il ne peut pas être redéfini.");
            } else {
                projected.customTypes.put(t.value().id(), t.value());
            }
        }
        List<Item<EntryRecord>> entries = new ArrayList<>();
        for (Item<EntryRecord> e : batch.entries()) {
            Item<EntryRecord> item = new Item<>(e.path(), withTimelineDefaults(e.value()));
            entries.add(item);
            entryPaths.putIfAbsent(item.value().id(), item.path());
            projected.entries.put(item.value().id(), item.value());
        }
        this.entries = entries;
        for (Item<TreeRecord> t : batch.trees()) projected.trees.put(t.value().id(), t.value());
        for (Item<TrackRecord> t : batch.tracks()) {
            trackPaths.putIfAbsent(t.value().id(), t.path());
            projected.tracks.put(t.value().id(), t.value());
        }
        for (Item<StoryRecord> st : batch.stories()) {
            storyPaths.putIfAbsent(st.value().id(), st.path());
            projected.stories.put(st.value().id(), st.value());
        }
        Map<ParentageRecord, String> parentagePaths = new HashMap<>();
        for (Item<ParentageRecord> p : batch.parentages()) {
            if (parentagePaths.putIfAbsent(p.value(), p.path()) != null) {
                warning(p.path(), p.value().parentId() + " → " + p.value().childId(), "Filiation en double dans le lot.");
            }
            projected.parentages.add(p.value());
        }
        Map<UnionRecord, String> unionPaths = new HashMap<>();
        for (Item<UnionRecord> u : batch.unions()) {
            if (unionPaths.putIfAbsent(u.value(), u.path()) != null) {
                warning(u.path(), u.value().firstId() + " + " + u.value().secondId(), "Union en double dans le lot.");
            }
            projected.unions.add(u.value());
        }

        checkBatchEntries();
        checkEvents();
        checkPlaces();
        checkTracks();
        checkStories();
        checkParentages(parentagePaths);
        checkUnions(unionPaths);
        checkTrees();
        return build(revision);
    }

    // --- Contrôles par objet du lot ---

    private void checkBatchEntries() {
        int mentionsUnpublished = 0;
        List<String> withCover = new ArrayList<>();
        List<String> withImages = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            Item<EntryRecord> item = entries.get(i);
            EntryRecord entry = item.value();
            String path = item.path();
            EntryRecord before = existing.entries.get(entry.id());
            if (before != null && !before.typeId().equals(entry.typeId())) {
                error(path + ".typeId", entry.id(), "Une fiche ne change pas de type par import (actuellement « "
                    + before.typeId() + " »).");
            }
            if (!projected.typeExists(entry.typeId())) {
                error(path + ".typeId", entry.id(), "Type inconnu : « " + entry.typeId() + " ».");
            }
            if (entry.title().isBlank()) error(path + ".title", entry.id(), "Le titre est vide.");
            if (batch.entryCovers().get(i).value() != null) withCover.add(entry.id());

            EditorialMarkdown.Analysis body;
            try {
                body = EditorialMarkdown.analyse(entry.bodyMarkdown());
            } catch (StackOverflowError e) {
                error(path + ".bodyMarkdown", entry.id(), "Contenu trop imbriqué (citations ou listes).");
                continue;
            }
            for (String target : body.mentionTargets()) {
                if (!projected.entries.containsKey(target)) {
                    error(path + ".bodyMarkdown", entry.id(), "Mention d'une fiche inconnue : « " + target + " ».");
                }
            }
            if (body.mentionTargets().stream().anyMatch(t -> projected.entries.containsKey(t) && !published.contains(t))) {
                mentionsUnpublished++;
            }
            if (!body.imageDestinations().isEmpty()) withImages.add(entry.id());
            for (String image : body.imageDestinations()) {
                // Contrat : seules les images déjà chargées dans l'univers (media:id), jamais d'URL distante.
                if (!image.matches("media:[a-z0-9][a-z0-9_-]{0,127}")) {
                    error(path + ".bodyMarkdown", entry.id(), "Image non autorisée : « " + image
                        + " » (attendu : media:identifiant).");
                }
            }
            for (String link : body.linkDestinations()) {
                if (!EditorialMarkdown.isSafeLink(link)) {
                    error(path + ".bodyMarkdown", entry.id(), "Lien non autorisé : « " + link + " ».");
                }
            }
            if (body.containsHtml()) {
                error(path + ".bodyMarkdown", entry.id(), "Le HTML brut n'est pas autorisé dans le contenu.");
            }
            boolean absolute = "character".equals(entry.typeId())
                || "event".equals(entry.typeId()) && ImportBatch.text(entry.data(), "parentId") == null;
            for (String field : List.of("birth", "death", "start", "end")) {
                Long value = dateValue(entry.data(), field);
                if (value == null) continue;
                if (Math.abs(value) > ContractLimits.MAX_DATE) error(path + ".data." + field, entry.id(), "Date hors limites.");
                if (isYearPrecision(entry.data(), field)) {
                    if (!absolute) {
                        error(path + ".data." + field + ".precision", entry.id(),
                            "« precision » ne s'applique qu'aux dates absolues, pas aux décalages d'une sous-frise.");
                    } else if (Math.floorMod(value, ContractTime.DAYS_PER_YEAR) != 0) {
                        error(path + ".data." + field + ".value", entry.id(),
                            "Une date à l'année près est le premier jour de son année (multiple de 365).");
                    }
                }
            }
            if ("character".equals(entry.typeId())) {
                Long birth = dateValue(entry.data(), "birth");
                Long death = dateValue(entry.data(), "death");
                if (birth != null && death != null && death < birth) {
                    error(path + ".data.death", entry.id(), "Le décès précède la naissance.");
                }
            }
            if (before != null && !before.equals(entry) && unpublishedChanges.contains(entry.id())) {
                warning(path, entry.id(), "Remplace des modifications de « " + entry.title()
                    + " » qui n'avaient pas encore été publiées.");
            }
        }
        // Pas encore de médias : les références sont acceptées mais sans effet (aucune image affichée).
        if (!withCover.isEmpty()) {
            warning(null, null, "Illustrations ignorées pour " + withCover.size() + " fiche(s), en attendant les "
                + "images : " + shortList(withCover) + ".");
        }
        if (!withImages.isEmpty()) {
            warning(null, null, "Images du texte affichées par leur description, en attendant les images : "
                + shortList(withImages) + ".");
        }
        if (!batch.ignoredMarkers().isEmpty()) {
            warning(null, null, "Marqueurs de carte ignorés (lieux enregistrés sans position) : "
                + shortList(batch.ignoredMarkers().stream().map(Item::value).toList()) + ".");
        }
        if (mentionsUnpublished > 0) {
            warning(null, null, mentionsUnpublished + " fiche(s) du lot mentionnent des fiches non publiées : "
                + "ces mentions s'afficheront sans lien tant que leurs cibles ne seront pas publiées.");
        }
    }

    // --- Contrôles de cohérence de l'état final ---

    private void checkEvents() {
        Map<String, String> parents = new HashMap<>();
        for (EntryRecord event : entriesOfType("event")) {
            JsonNode data = event.data();
            String path = entryPaths.get(event.id());
            String parentId = ImportBatch.text(data, "parentId");
            String trackId = ImportBatch.text(data, "trackId");
            Long start = dateValue(data, "start");
            Long end = dateValue(data, "end");

            if (parentId != null) {
                parents.put(event.id(), parentId);
                if (parentId.equals(event.id())) {
                    error(at(path, ".data.parentId"), event.id(), "Un événement ne peut pas être son propre parent.");
                } else if (!projected.isOfType(parentId, "event")) {
                    error(at(path, ".data.parentId"), event.id(), "Événement parent inconnu : « " + parentId + " ».");
                }
            }
            if (trackId != null) {
                TrackRecord track = projected.tracks.get(trackId);
                if (track == null) {
                    error(at(path, ".data.trackId"), event.id(), "Piste inconnue : « " + trackId + " ».");
                } else if (!Objects.equals(track.parentEventId(), parentId)) {
                    error(at(path, ".data.trackId"), event.id(), "La piste « " + trackId
                        + " » n'appartient pas à la frise de cet événement.");
                }
            }
            if (start == null && end != null) {
                error(at(path, ".data.end"), event.id(), "Un événement non daté ne peut pas avoir de fin.");
            }
            if (start != null && end != null && end < start) {
                error(at(path, ".data.end"), event.id(), "La fin précède le début.");
            }
            if (parentId != null && ((start != null && start < 0) || (end != null && end < 0))) {
                error(at(path, ".data.start"), event.id(),
                    "Dans une sous-frise, les dates sont des décalages positifs depuis le début de l'événement parent.");
            }
            checkWithinParent(event, path, parentId, start, end);
            JsonNode storyIds = data.path("storyIds");
            if (parentId != null && storyIds.size() > 0) {
                error(at(path, ".data.storyIds"), event.id(),
                    "Seul un événement de la frise principale (sans parent) peut appartenir à un récit.");
            }
            for (int i = 0; i < storyIds.size(); i++) {
                String storyId = storyIds.get(i).asString();
                if (!projected.stories.containsKey(storyId)) {
                    error(at(path, ".data.storyIds[" + i + "]"), event.id(), "Récit inconnu : « " + storyId + " ».");
                }
            }
        }
        checkChildUnitChanges();
        reportCycles(parents, "event", "Cycle d'événements parents");
    }

    /** Bornes du parent, seulement si elles sont exprimées dans la même unité que l'axe des enfants. */
    private void checkWithinParent(EntryRecord event, String path, String parentId, Long start, Long end) {
        if (parentId == null || start == null) return;
        EntryRecord parent = projected.entries.get(parentId);
        if (parent == null || !"event".equals(parent.typeId())) return;
        Long parentStart = dateValue(parent.data(), "start");
        Long parentEnd = dateValue(parent.data(), "end");
        if (parentStart == null || parentEnd == null) return;
        String childUnit = ImportBatch.text(parent.data(), "childUnit");
        String parentUnit = ownUnit(parent);
        // Parent racine (jours) : une fin « à l'année près » couvre toute son année ; l'année vaut 365 jours,
        // donc des enfants en années se comparent exactement. Sinon, seulement dans la même unité.
        long scale;
        if ("day".equals(parentUnit) && ("day".equals(childUnit) || "year".equals(childUnit))) {
            if (isYearPrecision(parent.data(), "end")) parentEnd += ContractTime.DAYS_PER_YEAR - 1;
            scale = "year".equals(childUnit) ? ContractTime.DAYS_PER_YEAR : 1;
        } else if (childUnit.equals(parentUnit)) {
            scale = 1;
        } else {
            return;
        }
        long duration = parentEnd - parentStart;
        long last = end != null ? end : start;
        if (last > duration / scale) {
            String message = "L'événement dépasse la fin de son événement parent « " + parent.title() + " » (durée : "
                + duration / scale + " " + UNIT_LABELS.get(childUnit) + ").";
            // Bloquant si le lot modifie l'enfant ou le parent ; un écart déjà enregistré (contrôle apparu avec
            // les jours) est seulement signalé, même si le lot renvoie ces fiches telles quelles (réimport d'un export).
            if (changedByBatch(event.id()) || changedByBatch(parentId)) {
                error(at(path, ".data.start"), event.id(), message);
            } else {
                warning(null, event.id(), message);
            }
        }
    }

    /** Unité dans laquelle un événement est daté : jours pour la frise principale, sinon l'axe de son parent. */
    private String ownUnit(EntryRecord event) {
        String parentId = ImportBatch.text(event.data(), "parentId");
        if (parentId == null) return "day";
        EntryRecord parent = projected.entries.get(parentId);
        return parent == null ? null : ImportBatch.text(parent.data(), "childUnit");
    }

    /** Changer l'unité d'une sous-frise exige de fournir aussi tous ses enfants datés (pas de conversion). */
    private void checkChildUnitChanges() {
        Set<String> inBatch = new HashSet<>(entryPaths.keySet());
        for (Item<EntryRecord> item : entries) {
            EntryRecord after = item.value();
            EntryRecord before = existing.entries.get(after.id());
            if (before == null || !"event".equals(after.typeId()) || !"event".equals(before.typeId())) continue;
            String oldUnit = ImportBatch.text(before.data(), "childUnit");
            String newUnit = ImportBatch.text(after.data(), "childUnit");
            if (Objects.equals(oldUnit, newUnit)) continue;
            List<String> missing = existing.entries.values().stream()
                .filter(e -> "event".equals(e.typeId()))
                .filter(e -> after.id().equals(ImportBatch.text(e.data(), "parentId")))
                .filter(e -> dateValue(e.data(), "start") != null)
                .map(EntryRecord::id)
                .filter(id -> !inBatch.contains(id))
                .sorted()
                .toList();
            if (!missing.isEmpty()) {
                error(item.path() + ".data.childUnit", after.id(), "Changer l'unité de la sous-frise exige de fournir"
                    + " aussi ses événements datés : " + shortList(missing) + ".");
            }
        }
    }

    private void checkPlaces() {
        Map<String, String> parents = new HashMap<>();
        for (EntryRecord place : entriesOfType("place")) {
            String path = entryPaths.get(place.id());
            String parentId = ImportBatch.text(place.data(), "parentId");
            if (parentId != null) {
                parents.put(place.id(), parentId);
                if (parentId.equals(place.id())) {
                    error(at(path, ".data.parentId"), place.id(), "Un lieu ne peut pas être son propre parent.");
                } else if (!projected.isOfType(parentId, "place")) {
                    error(at(path, ".data.parentId"), place.id(), "Lieu parent inconnu : « " + parentId + " ».");
                }
            }
        }
        reportCycles(parents, "place", "Cycle de lieux parents");
    }

    private void checkTracks() {
        for (TrackRecord track : projected.tracks.values()) {
            String parent = track.parentEventId();
            if (parent != null && !projected.isOfType(parent, "event")) {
                error(at(trackPaths.get(track.id()), ".parentEventId"), track.id(),
                    "Événement inconnu pour la piste : « " + parent + " ».");
            }
        }
    }

    private void checkStories() {
        if (batch.stories().stream().anyMatch(i -> !existing.stories.containsKey(i.value().id()))
                && projected.stories.size() > ContractLimits.MAX_STORIES_PER_UNIVERSE) {
            error("$.stories", null, "Trop de récits (" + ContractLimits.MAX_STORIES_PER_UNIVERSE + " au plus par univers).");
        }
        for (Item<StoryRecord> item : batch.stories()) {
            StoryRecord story = item.value();
            if (story.title().isBlank()) error(item.path() + ".title", story.id(), "Le titre est vide.");
            if (story.entryId() != null && !projected.entries.containsKey(story.entryId())) {
                error(item.path() + ".entryId", story.id(), "Fiche inconnue : « " + story.entryId() + " ».");
            }
        }
    }

    /**
     * Rétrocompatibilité : un événement fourni sans inMainTimeline ou storyIds garde ses valeurs actuelles
     * (ou, s'il est nouveau, apparaît dans la chronologie générale et dans aucun récit). Ce sont les deux seuls
     * champs facultatifs de data : un lot antérieur aux récits ne défait pas les rattachements.
     */
    private EntryRecord withTimelineDefaults(EntryRecord entry) {
        if (!"event".equals(entry.typeId())) return entry;
        JsonNode data = entry.data();
        EntryRecord before = existing.entries.get(entry.id());
        // Un sous-événement n'appartient à aucun récit : il ne garde pas les récits de son passé de racine.
        JsonNode previous = before != null && "event".equals(before.typeId())
            && ImportBatch.text(data, "parentId") == null ? before.data() : null;
        ObjectNode copy = (ObjectNode) data.deepCopy();
        if (ImportBatch.text(data, "parentId") != null) {
            // Sans effet sur un sous-événement : valeur neutre, pour qu'il réapparaisse s'il redevient racine.
            copy.put("inMainTimeline", true);
        } else if (!copy.has("inMainTimeline")) {
            JsonNode old = previous == null ? null : previous.get("inMainTimeline");
            copy.put("inMainTimeline", old == null || !old.isBoolean() || old.asBoolean());
        }
        if (!copy.has("storyIds")) {
            JsonNode old = previous == null ? null : previous.get("storyIds");
            copy.set("storyIds", old != null && old.isArray() ? old.deepCopy() : copy.arrayNode());
        }
        // Ordre canonique (comme l'administration) : le même ensemble ne compte pas comme une modification.
        List<String> ids = new ArrayList<>();
        copy.get("storyIds").forEach(id -> ids.add(id.asString()));
        ids.sort(null);
        ArrayNode sorted = copy.arrayNode();
        ids.forEach(sorted::add);
        copy.set("storyIds", sorted);
        return new EntryRecord(entry.id(), entry.typeId(), entry.title(), entry.bodyMarkdown(), copy);
    }

    private void checkParentages(Map<ParentageRecord, String> paths) {
        Map<String, List<String>> children = new HashMap<>();
        for (ParentageRecord p : projected.parentages) {
            String path = paths.get(p);
            String label = p.parentId() + " → " + p.childId();
            if (p.parentId().equals(p.childId())) {
                error(path, label, "Un personnage ne peut pas être son propre parent.");
                continue;
            }
            requireCharacter(path, ".parentId", label, p.parentId());
            requireCharacter(path, ".childId", label, p.childId());
            children.computeIfAbsent(p.parentId(), k -> new ArrayList<>()).add(p.childId());
        }
        // Cycle de filiation : un personnage serait son propre ancêtre (parcours en profondeur itératif).
        Map<String, Integer> color = new HashMap<>();
        Set<String> inCycle = new LinkedHashSet<>();
        for (String root : children.keySet()) {
            if (color.containsKey(root)) continue;
            Deque<String> stack = new ArrayDeque<>();
            Deque<java.util.Iterator<String>> iterators = new ArrayDeque<>();
            stack.push(root);
            iterators.push(children.getOrDefault(root, List.of()).iterator());
            color.put(root, 1);
            while (!stack.isEmpty()) {
                java.util.Iterator<String> it = iterators.peek();
                if (it.hasNext()) {
                    String next = it.next();
                    Integer c = color.get(next);
                    if (c == null) {
                        color.put(next, 1);
                        stack.push(next);
                        iterators.push(children.getOrDefault(next, List.of()).iterator());
                    } else if (c == 1) {
                        // Les personnages entre « next » et le sommet de pile forment le cycle.
                        for (String s : stack) {
                            inCycle.add(s);
                            if (s.equals(next)) break;
                        }
                    }
                } else {
                    color.put(stack.pop(), 2);
                    iterators.pop();
                }
            }
        }
        if (!inCycle.isEmpty()) {
            error(firstPath(paths, inCycle), null,
                "Cycle de filiation : " + shortList(inCycle.stream().sorted().toList()) + ".");
        }
    }

    private void checkUnions(Map<UnionRecord, String> paths) {
        for (UnionRecord u : projected.unions) {
            String path = paths.get(u);
            String label = u.firstId() + " + " + u.secondId();
            if (u.firstId().equals(u.secondId())) {
                error(path, label, "Une union réunit deux personnages différents.");
                continue;
            }
            requireCharacter(path, ".characterIds", label, u.firstId());
            requireCharacter(path, ".characterIds", label, u.secondId());
        }
    }

    private void checkTrees() {
        for (Item<TreeRecord> item : batch.trees()) {
            for (int i = 0; i < item.value().characterIds().size(); i++) {
                String id = item.value().characterIds().get(i);
                if (!projected.isOfType(id, "character")) {
                    error(item.path() + ".characterIds[" + i + "]", item.value().id(),
                        "Personnage inconnu : « " + id + " ».");
                }
            }
            if (item.value().title().isBlank()) error(item.path() + ".title", item.value().id(), "Le titre est vide.");
        }
        for (Item<TrackRecord> item : batch.tracks()) {
            if (item.value().title().isBlank()) error(item.path() + ".title", item.value().id(), "Le titre est vide.");
        }
        for (Item<TypeRecord> item : batch.types()) {
            if (item.value().label().isBlank()) error(item.path() + ".label", item.value().id(), "Le libellé est vide.");
        }
    }

    // --- Bilan ---

    private ImportPlan build(long revision) {
        List<Change> changes = new ArrayList<>();
        List<TypeRecord> types = new ArrayList<>();
        Counts typeCounts = diff("types", batch.types(), existing.customTypes, TypeRecord::id, TypeRecord::label,
            types, changes);
        List<EntryRecord> entries = new ArrayList<>();
        Counts entryCounts = diff("entries", this.entries, existing.entries, EntryRecord::id, EntryRecord::title,
            entries, changes);
        List<TreeRecord> trees = new ArrayList<>();
        Counts treeCounts = diff("trees", batch.trees(), existing.trees, TreeRecord::id, TreeRecord::title,
            trees, changes);
        List<TrackRecord> tracks = new ArrayList<>();
        Counts trackCounts = diff("tracks", batch.tracks(), existing.tracks, TrackRecord::id, TrackRecord::title,
            tracks, changes);
        List<StoryRecord> stories = new ArrayList<>();
        Counts storyCounts = diff("stories", batch.stories(), existing.stories, StoryRecord::id, StoryRecord::title,
            stories, changes);

        Set<ParentageRecord> newParentages = new LinkedHashSet<>();
        for (Item<ParentageRecord> p : batch.parentages()) {
            if (!existing.parentages.contains(p.value())) newParentages.add(p.value());
        }
        Set<UnionRecord> newUnions = new LinkedHashSet<>();
        for (Item<UnionRecord> u : batch.unions()) {
            if (!existing.unions.contains(u.value())) newUnions.add(u.value());
        }
        int distinctParentages = new HashSet<>(batch.parentages().stream().map(Item::value).toList()).size();
        int distinctUnions = new HashSet<>(batch.unions().stream().map(Item::value).toList()).size();

        boolean valid = errorCount == 0;
        ImportReport report = new ImportReport(revision, valid, false, typeCounts, entryCounts, treeCounts,
            trackCounts, storyCounts,
            new RelationCounts(newParentages.size(), distinctParentages - newParentages.size()),
            new RelationCounts(newUnions.size(), distinctUnions - newUnions.size()),
            changes,
            List.copyOf(errors), errorCount,
            List.copyOf(warnings));
        if (!valid) return ImportPlan.rejected(report);
        return new ImportPlan(report, types, entries, trees, tracks, stories, List.copyOf(newParentages), List.copyOf(newUnions));
    }

    private <T> Counts diff(String collection, List<Item<T>> items, Map<String, T> before,
                            Function<T, String> id, Function<T, String> title, List<T> writes, List<Change> changes) {
        int created = 0;
        int updated = 0;
        int unchanged = 0;
        Set<String> seen = new HashSet<>();
        for (Item<T> item : items) {
            T value = item.value();
            if (!seen.add(id.apply(value))) continue;
            T old = before.get(id.apply(value));
            if (old == null) {
                created++;
                writes.add(value);
                changes.add(new Change(collection, id.apply(value), title.apply(value), Kind.CREATED));
            } else if (!old.equals(value)) {
                updated++;
                writes.add(value);
                changes.add(new Change(collection, id.apply(value), title.apply(value), Kind.UPDATED));
            } else {
                unchanged++;
            }
        }
        return new Counts(created, updated, unchanged);
    }

    // --- Outils ---

    private <T> void checkDuplicates(String collection, List<Item<T>> items, Function<T, String> id) {
        Map<String, String> first = new HashMap<>();
        for (Item<T> item : items) {
            String previous = first.putIfAbsent(id.apply(item.value()), item.path());
            if (previous != null) {
                error(item.path() + ".id", id.apply(item.value()),
                    "Identifiant en double dans « " + collection + " » (déjà en " + previous + ").");
            }
        }
    }

    private void requireCharacter(String path, String field, String label, String id) {
        if (!projected.isOfType(id, "character")) {
            error(at(path, field), label, "Personnage inconnu : « " + id + " ».");
        }
    }

    /** Signale une fois chaque cycle d'une relation « un parent au plus ». */
    private void reportCycles(Map<String, String> parents, String type, String message) {
        Set<String> reported = new HashSet<>();
        for (String start : parents.keySet()) {
            Map<String, Integer> order = new HashMap<>();
            List<String> chain = new ArrayList<>();
            String current = start;
            while (current != null && !order.containsKey(current) && !reported.contains(current)) {
                order.put(current, chain.size());
                chain.add(current);
                current = parents.get(current);
            }
            if (current != null && order.containsKey(current)) {
                List<String> cycle = chain.subList(order.get(current), chain.size());
                if (cycle.size() > 1) {
                    error(firstEntryPath(cycle), cycle.getFirst(), message + " : " + shortList(cycle) + ".");
                }
            }
            reported.addAll(chain);
        }
    }

    private List<EntryRecord> entriesOfType(String type) {
        return projected.entries.values().stream().filter(e -> type.equals(e.typeId())).toList();
    }

    private String firstEntryPath(List<String> ids) {
        return ids.stream().map(entryPaths::get).filter(Objects::nonNull).findFirst().orElse(null);
    }

    private static String firstPath(Map<ParentageRecord, String> paths, Set<String> ids) {
        return paths.entrySet().stream()
            .filter(e -> ids.contains(e.getKey().parentId()) && ids.contains(e.getKey().childId()))
            .map(Map.Entry::getValue).findFirst().orElse(null);
    }

    private static String shortList(List<String> ids) {
        return ids.size() <= 10 ? String.join(", ", ids)
            : String.join(", ", ids.subList(0, 10)) + "… (" + ids.size() + " au total)";
    }

    private static String at(String path, String field) {
        return path == null ? null : path + field;
    }

    /** Vrai si le lot crée ou modifie cette fiche (la renvoyer à l'identique ne compte pas). */
    private boolean changedByBatch(String id) {
        return entryPaths.containsKey(id) && !Objects.equals(existing.entries.get(id), projected.entries.get(id));
    }

    private static boolean isYearPrecision(JsonNode data, String field) {
        JsonNode date = data == null ? null : data.get(field);
        return date != null && date.isObject() && "year".equals(ImportBatch.text(date, "precision"));
    }

    /** Valeur de placement d'une date du contrat, ou null si la date est absente. */
    static Long dateValue(JsonNode data, String field) {
        JsonNode date = data == null ? null : data.get(field);
        if (date == null || date.isNull()) return null;
        return date.get("value").asLong();
    }

    private void error(String path, String id, String message) {
        errorCount++;
        if (errors.size() < ImportReport.MAX_LISTED_ERRORS) errors.add(new ImportIssue(path, id, message));
    }

    private void warning(String path, String id, String message) {
        warnings.add(new ImportIssue(path, id, message));
    }
}
