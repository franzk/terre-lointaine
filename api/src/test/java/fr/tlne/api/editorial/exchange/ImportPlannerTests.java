package fr.tlne.api.editorial.exchange;

import static org.assertj.core.api.Assertions.assertThat;

import fr.tlne.api.editorial.EditorialState;
import fr.tlne.api.editorial.EditorialState.EntryRecord;
import fr.tlne.api.editorial.EditorialState.StoryRecord;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Règles temporelles et pistes du contrat, sans base de données. */
class ImportPlannerTests {

    private final JsonMapper json = JsonMapper.builder().build();

    private ImportPlan plan(EditorialState existing, String batch) {
        JsonNode root = json.readTree(batch);
        return ImportPlanner.plan(0, "u", existing, Set.of(), Set.of(), ImportBatch.from(root));
    }

    private static String event(String id, String parent, String start, String end, String unit, String track) {
        return """
            {"id":"%s","typeId":"event","title":"%s","bodyMarkdown":"","coverMediaId":null,
             "data":{"parentId":%s,"start":%s,"end":%s,"childUnit":"%s","trackId":%s}}"""
            .formatted(id, id, quote(parent), date(start), date(end), unit, quote(track));
    }

    private static String quote(String s) { return s == null ? "null" : "\"" + s + "\""; }

    private static String date(String v) { return v == null ? "null" : "{\"value\":" + v + ",\"approximate\":false}"; }

    private static String batch(String entries, String tracks) {
        return "{\"schemaVersion\":\"1.1\",\"universeId\":\"u\",\"entries\":[" + entries + "],\"tracks\":[" + tracks + "]}";
    }

    private String errors(ImportPlan plan) {
        return plan.report().errors().toString();
    }

    @Test
    void negativeYearsAndMinuteSubTimelineAreAccepted() {
        ImportPlan plan = plan(new EditorialState(), batch(
            event("guerre", null, "-120", "-100", "minute", null) + ","
                + event("assaut", "guerre", "0", "15", "minute", "nord") + ","
                + event("repli", "guerre", "65", null, "minute", "sud"),
            "{\"id\":\"nord\",\"title\":\"Nord\",\"parentEventId\":\"guerre\",\"order\":0},"
                + "{\"id\":\"sud\",\"title\":\"Sud\",\"parentEventId\":\"guerre\",\"order\":1}"));
        assertThat(plan.report().valid()).as(errors(plan)).isTrue();
    }

    @Test
    void endBeforeStartAndNegativeOffsetsAreRefused() {
        ImportPlan plan = plan(new EditorialState(), batch(
            event("a", null, "10", "5", "year", null) + "," + event("b", "a", "-1", null, "year", null), ""));
        assertThat(errors(plan)).contains("La fin précède le début").contains("décalages positifs");
    }

    @Test
    void childBeyondAComparableParentIsRefused() {
        // Parent daté en jours, enfants en jours : comparable. 30 > durée 20.
        ImportPlan plan = plan(new EditorialState(), batch(
            event("a", null, "100", "120", "day", null) + "," + event("b", "a", "30", null, "day", null), ""));
        assertThat(errors(plan)).contains("dépasse la fin");
        // Enfants en minutes : pas de conversion inventée, donc pas de contrôle.
        plan = plan(new EditorialState(), batch(
            event("a", null, "100", "120", "minute", null) + "," + event("b", "a", "3000", null, "year", null), ""));
        assertThat(plan.report().valid()).as(errors(plan)).isTrue();
    }

    @Test
    void trackMustBelongToTheEventTimeline() {
        ImportPlan plan = plan(new EditorialState(), batch(
            event("a", null, "1", null, "year", "principale"),
            "{\"id\":\"principale\",\"title\":\"P\",\"parentEventId\":\"autre\",\"order\":0}"));
        assertThat(errors(plan)).contains("n'appartient pas à la frise").contains("Événement inconnu pour la piste");
    }

    @Test
    void changingChildUnitRequiresTheDatedChildren() {
        EditorialState existing = new EditorialState();
        JsonNode parent = json.readTree(event("a", null, "1", null, "year", null));
        JsonNode child = json.readTree(event("b", "a", "3", null, "year", null));
        existing.entries.put("a", new EntryRecord("a", "event", "a", "", parent.get("data")));
        existing.entries.put("b", new EntryRecord("b", "event", "b", "", child.get("data")));

        ImportPlan refused = plan(existing, batch(event("a", null, "1", null, "minute", null), ""));
        assertThat(errors(refused)).contains("Changer l'unité").contains("b");

        ImportPlan accepted = plan(existing, batch(
            event("a", null, "1", null, "minute", null) + "," + event("b", "a", "180", null, "minute", null), ""));
        assertThat(accepted.report().valid()).as(errors(accepted)).isTrue();
    }

    @Test
    void version10AbsoluteYearsBecomeDaysWithYearPrecision() {
        String character = """
            {"id":"c","typeId":"character","title":"C","bodyMarkdown":"","coverMediaId":null,
             "data":{"birth":{"value":-2,"approximate":true},"death":null}}""";
        ImportPlan plan = plan(new EditorialState(), batch(
            event("a", null, "120", "125", "hour", null) + "," + event("b", "a", "3", null, "hour", null) + ","
                + character, "").replace("\"1.1\"", "\"1.0\""));
        assertThat(plan.report().valid()).as(errors(plan)).isTrue();
        JsonNode a = entry(plan, "a").data();
        assertThat(a.get("start").get("value").asLong()).isEqualTo(120 * 365);
        assertThat(a.get("start").get("precision").asString()).isEqualTo("year");
        assertThat(a.get("end").get("value").asLong()).isEqualTo(125 * 365);
        assertThat(a.get("inMainTimeline").asBoolean()).isTrue();
        assertThat(a.get("storyIds").size()).isZero();
        // Décalage de sous-frise : inchangé.
        assertThat(entry(plan, "b").data().get("start").get("value").asLong()).isEqualTo(3);
        assertThat(entry(plan, "c").data().get("birth").get("value").asLong()).isEqualTo(-2 * 365);
    }

    @Test
    void storiesAreCheckedAgainstTheFinalState() {
        String story = "{\"id\":\"s\",\"title\":\"S\",\"summary\":null,\"entryId\":\"absente\",\"order\":0}";
        String batch = "{\"schemaVersion\":\"1.1\",\"universeId\":\"u\",\"entries\":["
            + withStories(event("a", null, "1", null, "day", null), "\"s\",\"inconnu\"") + ","
            + withStories(event("b", "a", "1", null, "day", null), "\"s\"")
            + "],\"stories\":[" + story + "]}";
        ImportPlan plan = plan(new EditorialState(), batch);
        assertThat(errors(plan)).contains("Récit inconnu : « inconnu »").contains("Seul un événement de la frise principale")
            .contains("Fiche inconnue : « absente »").doesNotContain("Récit inconnu : « s »");
    }

    @Test
    void omittedTimelineFieldsKeepTheirCurrentValues() {
        EditorialState existing = new EditorialState();
        existing.stories.put("s", new StoryRecord("s", "S", null, null, 0));
        JsonNode current = json.readTree(withStories(event("a", null, "1", null, "day", null), "\"s\""));
        ((tools.jackson.databind.node.ObjectNode) current.get("data")).put("inMainTimeline", false);
        existing.entries.put("a", new EntryRecord("a", "event", "a", "", current.get("data")));

        ImportPlan plan = plan(existing, batch(event("a", null, "1", null, "day", null), ""));
        assertThat(plan.report().valid()).as(errors(plan)).isTrue();
        assertThat(plan.report().entries().unchanged()).isEqualTo(1);
    }

    @Test
    void subTimelinesUnderAYearPrecisionParentAreCheckedOverTheWholeYear() {
        String parent = event("a", null, "4380", "4380", "day", null).replace("\"approximate\":false}", "\"approximate\":false,\"precision\":\"year\"}");
        ImportPlan plan = plan(new EditorialState(), batch(parent + "," + event("b", "a", "300", null, "day", null), ""));
        assertThat(plan.report().valid()).as(errors(plan)).isTrue();
        plan = plan(new EditorialState(), batch(parent + "," + event("b", "a", "365", null, "day", null), ""));
        assertThat(errors(plan)).contains("dépasse la fin");
        // Enfants en années sous un parent en jours : 365 jours par an, conversion exacte.
        String decade = event("a", null, "0", "3650", "year", null);
        plan = plan(new EditorialState(), batch(decade + "," + event("b", "a", "11", null, "year", null), ""));
        assertThat(errors(plan)).contains("dépasse la fin").contains("10 années");
    }

    @Test
    void yearPrecisionOnlyForAbsoluteDatesOnAYearStart() {
        String misaligned = event("a", null, "4381", null, "day", null).replace("\"approximate\":false}", "\"approximate\":false,\"precision\":\"year\"}");
        String offset = event("b", "c", "3", null, "day", null).replace("\"approximate\":false}", "\"approximate\":false,\"precision\":\"year\"}");
        ImportPlan plan = plan(new EditorialState(), batch(misaligned + "," + offset + "," + event("c", null, "0", null, "day", null), ""));
        assertThat(errors(plan)).contains("premier jour de son année").contains("ne s'applique qu'aux dates absolues");
    }

    @Test
    void storyIdsAreCanonicalAndASubEventLeavesItsStories() {
        EditorialState existing = new EditorialState();
        existing.stories.put("s", new StoryRecord("s", "S", null, null, 0));
        existing.stories.put("t", new StoryRecord("t", "T", null, null, 1));
        JsonNode current = json.readTree(withStories(event("a", null, "1", null, "day", null), "\"s\",\"t\""));
        ((tools.jackson.databind.node.ObjectNode) current.get("data")).put("inMainTimeline", true);
        existing.entries.put("a", new EntryRecord("a", "event", "a", "", current.get("data")));
        existing.entries.put("p", new EntryRecord("p", "event", "p", "",
            json.readTree(event("p", null, "0", null, "day", null)).get("data")));
        // Même ensemble dans un autre ordre : identique.
        ImportPlan plan = plan(existing, batch(withStories(event("a", null, "1", null, "day", null), "\"t\",\"s\""), ""));
        assertThat(plan.report().entries().unchanged()).as(errors(plan)).isEqualTo(1);
        // Devient sous-événement par un lot qui ignore les récits : accepté, sans récit.
        plan = plan(existing, batch(event("a", "p", "1", null, "day", null), ""));
        assertThat(plan.report().valid()).as(errors(plan)).isTrue();
        assertThat(entry(plan, "a").data().get("storyIds").size()).isZero();
    }

    @Test
    void anOverflowAlreadyStoredIsOnlyAWarningForUnrelatedBatches() {
        EditorialState existing = new EditorialState();
        // Comme en base : champs des récits présents.
        existing.entries.put("a", new EntryRecord("a", "event", "a", "", stored(event("a", null, "0", "2", "day", null))));
        existing.entries.put("b", new EntryRecord("b", "event", "b", "", stored(event("b", "a", "5", null, "day", null))));
        ImportPlan plan = plan(existing, batch(event("c", null, "9", null, "day", null), ""));
        assertThat(plan.report().valid()).as(errors(plan)).isTrue();
        assertThat(plan.report().warnings().toString()).contains("dépasse la fin");
        // Réimport à l'identique (export complet) : toujours un simple avertissement.
        plan = plan(existing, batch(event("a", null, "0", "2", "day", null) + "," + event("b", "a", "5", null, "day", null), ""));
        assertThat(plan.report().valid()).as(errors(plan)).isTrue();
        plan = plan(existing, batch(event("b", "a", "6", null, "day", null), ""));
        assertThat(errors(plan)).contains("dépasse la fin");
    }

    private JsonNode stored(String event) {
        tools.jackson.databind.node.ObjectNode data =
            (tools.jackson.databind.node.ObjectNode) json.readTree(withStories(event, "")).get("data");
        return data.put("inMainTimeline", true);
    }

    private static String withStories(String event, String ids) {
        return event.replace("\"trackId\"", "\"storyIds\":[" + ids + "],\"trackId\"");
    }

    private static EntryRecord entry(ImportPlan plan, String id) {
        return plan.entries().stream().filter(e -> e.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void nativeTypesCannotBeRedefined() {
        ImportPlan plan = plan(new EditorialState(),
            "{\"schemaVersion\":\"1.0\",\"universeId\":\"u\",\"types\":[{\"id\":\"place\",\"label\":\"Endroits\"}]}");
        assertThat(errors(plan)).contains("Type natif réservé");
    }
}
