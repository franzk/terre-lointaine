package fr.tlne.api.editorial.exchange;

import static org.assertj.core.api.Assertions.assertThat;

import fr.tlne.api.editorial.EditorialState;
import fr.tlne.api.editorial.EditorialState.EntryRecord;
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
        return "{\"schemaVersion\":\"1.0\",\"universeId\":\"u\",\"entries\":[" + entries + "],\"tracks\":[" + tracks + "]}";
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
        // Parent daté en années, enfants en années : comparable. 30 > durée 20.
        ImportPlan plan = plan(new EditorialState(), batch(
            event("a", null, "100", "120", "year", null) + "," + event("b", "a", "30", null, "year", null), ""));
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
    void nativeTypesCannotBeRedefined() {
        ImportPlan plan = plan(new EditorialState(),
            "{\"schemaVersion\":\"1.0\",\"universeId\":\"u\",\"types\":[{\"id\":\"place\",\"label\":\"Endroits\"}]}");
        assertThat(errors(plan)).contains("Type natif réservé");
    }
}
