package fr.tlne.api.editorial;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import fr.tlne.api.TestcontainersConfiguration;
import fr.tlne.api.auth.Browser;
import fr.tlne.api.auth.LoginThrottle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

@SpringBootTest(properties = "tl.setup-token=" + EditorialFlowTests.TOKEN)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class EditorialFlowTests {

    static final String TOKEN = "jeton-de-test-suffisamment-long";
    static final String PASSWORD = "un mot de passe solide";
    static final String UNIVERSE = "terre-lointaine";
    static final String BASE = "/api/admin/universes/" + UNIVERSE;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired LoginThrottle throttle;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JsonMapper json;
    @Autowired fr.tlne.api.editorial.exchange.ImportSchema schema;

    Browser franz;

    @BeforeEach
    void installed() throws Exception {
        jdbc.execute("DELETE FROM spring_session");
        jdbc.execute("DELETE FROM known_device");
        jdbc.execute("DELETE FROM universe");
        jdbc.execute("DELETE FROM owner");
        throttle.reset();
        franz = new Browser(mvc, "203.0.113.1");
        franz.perform(get("/api/auth/session"));
        MockHttpServletResponse setup = postJson(franz, "/api/auth/setup",
            "{\"token\":\"%s\",\"username\":\"franz\",\"password\":\"%s\"}".formatted(TOKEN, PASSWORD));
        assertThat(setup.getStatus()).isEqualTo(200);
        // La connexion renouvelle le jeton CSRF : le front le redemande, comme ici.
        franz.perform(get("/api/auth/session"));
    }

    // --- Outils ---

    private static MockHttpServletResponse postJson(Browser browser, String path, String body) throws Exception {
        return browser.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)).getResponse();
    }

    private static MockHttpServletResponse getPath(Browser browser, String path) throws Exception {
        return browser.perform(get(path)).getResponse();
    }

    private JsonNode read(MockHttpServletResponse response) throws Exception {
        return json.readTree(response.getContentAsString(StandardCharsets.UTF_8));
    }

    private ObjectNode example() throws Exception {
        return (ObjectNode) json.readTree(new ClassPathResource("import/exemple-1.0.json").getInputStream());
    }

    /** Exemple publié du contrat 1.1 (docs/contrat), ramené à l'univers de test. */
    private ObjectNode example11() throws Exception {
        ObjectNode batch = (ObjectNode) json.readTree(
            Files.readString(Path.of("../docs/contrat/exemple-import.json")));
        return batch.put("universeId", UNIVERSE);
    }

    private static MockHttpServletResponse putJson(Browser browser, String path, String body) throws Exception {
        return browser.perform(put(path).contentType(MediaType.APPLICATION_JSON).content(body)).getResponse();
    }

    private JsonNode preview(Browser browser, String body) throws Exception {
        MockHttpServletResponse response = postJson(browser, BASE + "/import/preview", body);
        assertThat(response.getStatus()).isEqualTo(200);
        return read(response);
    }

    /** Aperçu puis confirmation, comme le front. */
    private JsonNode importBatch(String body) throws Exception {
        JsonNode report = preview(franz, body);
        assertThat(report.get("errors").toString()).isEqualTo("[]");
        MockHttpServletResponse applied = postJson(franz, BASE + "/import?revision=" + report.get("revision").asLong(), body);
        assertThat(applied.getStatus()).isEqualTo(200);
        return read(applied);
    }

    private static ObjectNode entry(ObjectNode batch, String id) {
        for (JsonNode e : batch.get("entries")) if (e.get("id").asString().equals(id)) return (ObjectNode) e;
        throw new IllegalArgumentException(id);
    }

    private Browser anonymous() {
        return new Browser(mvc, "203.0.113.50");
    }

    // --- Import ---

    @Test
    void previewWritesNothingThenApplyCreatesEverything() throws Exception {
        String body = example().toString();
        JsonNode report = preview(franz, body);
        assertThat(report.get("valid").asBoolean()).isTrue();
        assertThat(report.get("applied").asBoolean()).isFalse();
        assertThat(report.at("/entries/created").asInt()).isEqualTo(11);
        assertThat(report.at("/types/created").asInt()).isEqualTo(1);
        assertThat(report.at("/parentages/added").asInt()).isEqualTo(2);
        assertThat(report.at("/unions/added").asInt()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM entry", Integer.class)).isZero();

        JsonNode applied = postAndRead(body, report.get("revision").asLong());
        assertThat(applied.get("applied").asBoolean()).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM entry", Integer.class)).isEqualTo(11);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM family_tree_member", Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM track", Integer.class)).isEqualTo(2);
        // L'import ne publie rien.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM public_entry", Integer.class)).isZero();
    }

    private JsonNode postAndRead(String body, long revision) throws Exception {
        MockHttpServletResponse response = postJson(franz, BASE + "/import?revision=" + revision, body);
        assertThat(response.getStatus()).isEqualTo(200);
        return read(response);
    }

    @Test
    void reimportingTheSameBatchChangesNothing() throws Exception {
        String body = example().toString();
        importBatch(body);
        long revision = jdbc.queryForObject("SELECT revision FROM universe", Long.class);

        JsonNode again = importBatch(body);
        assertThat(again.at("/entries/unchanged").asInt()).isEqualTo(11);
        assertThat(again.at("/entries/created").asInt()).isZero();
        assertThat(again.at("/parentages/existing").asInt()).isEqualTo(2);
        assertThat(again.get("changes").size()).isZero();
        assertThat(jdbc.queryForObject("SELECT revision FROM universe", Long.class)).isEqualTo(revision);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM parentage", Integer.class)).isEqualTo(2);
    }

    @Test
    void exportReimportsIdentically() throws Exception {
        importBatch(example().toString());
        MockHttpServletResponse export = getPath(franz, BASE + "/export");
        assertThat(export.getStatus()).isEqualTo(200);
        assertThat(export.getHeader("Content-Disposition")).contains("attachment");
        JsonNode report = preview(franz, export.getContentAsString(StandardCharsets.UTF_8));
        assertThat(report.get("valid").asBoolean()).isTrue();
        assertThat(report.at("/entries/unchanged").asInt()).isEqualTo(11);
        assertThat(report.get("changes").size()).isZero();
    }

    @Test
    void confirmationIsRefusedWhenTheStateChangedSincePreview() throws Exception {
        ObjectNode batch = example();
        JsonNode report = preview(franz, batch.toString());
        importBatch(batch.toString());
        MockHttpServletResponse stale = postJson(franz,
            BASE + "/import?revision=" + report.get("revision").asLong(), batch.toString());
        assertThat(stale.getStatus()).isEqualTo(409);
    }

    @Test
    void unknownReferenceBlocksTheWholeBatch() throws Exception {
        ObjectNode batch = example();
        entry(batch, "lieu-b").put("bodyMarkdown", "Près de [[fiche:inconnue|Ailleurs]].");
        JsonNode report = preview(franz, batch.toString());
        assertThat(report.get("valid").asBoolean()).isFalse();
        assertThat(report.get("errors").get(0).get("path").asString()).isEqualTo("$.entries[4].bodyMarkdown");
        assertThat(report.get("errors").get(0).get("message").asString()).contains("inconnue");

        MockHttpServletResponse applied = postJson(franz, BASE + "/import?revision=" + report.get("revision").asLong(),
            batch.toString());
        assertThat(applied.getStatus()).isEqualTo(422);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM entry", Integer.class)).isZero();
    }

    @Test
    void cyclesAreRefused() throws Exception {
        ObjectNode batch = example();
        ArrayNode parentages = (ArrayNode) batch.get("parentages");
        parentages.addObject().put("parentId", "personne-c").put("childId", "personne-a");
        ((ObjectNode) entry(batch, "lieu-a").get("data")).put("parentId", "lieu-b");
        JsonNode report = preview(franz, batch.toString());
        assertThat(report.get("valid").asBoolean()).isFalse();
        assertThat(report.get("errors").toString()).contains("Cycle de filiation").contains("Cycle de lieux");
    }

    @Test
    void schemaErrorsCarryTheirJsonPath() throws Exception {
        ObjectNode batch = example();
        entry(batch, "personne-a").remove("title");
        JsonNode report = preview(franz, batch.toString());
        assertThat(report.get("valid").asBoolean()).isFalse();
        assertThat(report.get("errors").toString()).contains("$.entries[0]");
    }

    @Test
    void unreadableJsonIsReported() throws Exception {
        JsonNode report = preview(franz, "{\"schemaVersion\": \"1.0\", \"schemaVersion\": \"1.0\"}");
        assertThat(report.get("valid").asBoolean()).isFalse();
        assertThat(report.get("errors").get(0).get("message").asString()).contains("JSON illisible");
    }

    @Test
    void otherUniverseInTheBatchIsRefused() throws Exception {
        ObjectNode batch = example();
        batch.put("universeId", "univers-demo");
        JsonNode report = preview(franz, batch.toString());
        assertThat(report.get("valid").asBoolean()).isFalse();
        assertThat(report.get("errors").get(0).get("path").asString()).isEqualTo("$.universeId");
    }

    @Test
    void mediaReferencesAreIgnoredWithWarningsUntilMediaExist() throws Exception {
        ObjectNode batch = example();
        entry(batch, "personne-a").put("coverMediaId", "portrait");
        entry(batch, "personne-b").put("bodyMarkdown", "![Portrait](media:portrait) ![Pistage](https://exemple.fr/p.png) <b>gras</b> [x](javascript:alert(1))");
        JsonNode report = preview(franz, batch.toString());
        // HTML brut, lien dangereux et image distante restent des erreurs ; les médias ne sont que signalés.
        assertThat(report.get("errorCount").asInt()).isEqualTo(3);
        assertThat(report.get("warnings").toString()).contains("Illustrations ignorées").contains("Images du texte");
    }

    @Test
    void markersAndMapsAreIgnoredAndReimportStaysIdentical() throws Exception {
        ObjectNode batch = example();
        ObjectNode marker = ((ObjectNode) entry(batch, "lieu-a").get("data")).putObject("marker");
        marker.put("mapId", "carte").put("x", 0.5).put("y", 0.5);
        batch.putArray("maps").addObject().put("id", "carte").put("title", "Carte").put("mediaId", "image-carte");
        JsonNode report = importBatch(batch.toString());
        assertThat(report.get("warnings").toString()).contains("Marqueurs de carte ignorés").contains("Cartes ignorées");
        assertThat(jdbc.queryForObject("SELECT data->>'marker' FROM entry WHERE id = 'lieu-a'", String.class)).isNull();

        JsonNode again = preview(franz, batch.toString());
        assertThat(again.at("/entries/unchanged").asInt()).isEqualTo(11);
    }

    // --- Publication et site public ---

    @Test
    void draftsNeverReachThePublicApi() throws Exception {
        importBatch(example().toString());
        Browser visitor = anonymous();
        assertThat(getPath(visitor, "/api/public/universes/" + UNIVERSE + "/entries/personne-a").getStatus()).isEqualTo(404);
        JsonNode portal = read(getPath(visitor, "/api/public/universes/" + UNIVERSE));
        assertThat(portal.get("types").size()).isEqualTo(5);
        assertThat(portal.get("types").toString()).doesNotContain("artifact");
        assertThat(getPath(visitor, "/api/public/universes/" + UNIVERSE + "/types/artifact").getStatus()).isEqualTo(404);
        JsonNode characters = read(getPath(visitor, "/api/public/universes/" + UNIVERSE + "/types/character"));
        assertThat(characters.get("entries").size()).isZero();
    }

    @Test
    void publishingCopiesTheWorkingVersionAndHidesMentionsOfDrafts() throws Exception {
        importBatch(example().toString());
        assertThat(postJson(franz, BASE + "/entries/personne-a/publish", "").getStatus()).isEqualTo(200);

        Browser visitor = anonymous();
        JsonNode page = read(getPath(visitor, "/api/public/universes/" + UNIVERSE + "/entries/personne-a"));
        assertThat(page.get("title").asString()).isEqualTo("Personne A");
        assertThat(page.get("typeLabel").asString()).isEqualTo("Personnages");
        // personne-c n'est pas publiée : libellé neutre, sans lien ni identifiant.
        assertThat(page.get("html").asString()).contains("mention--hidden").doesNotContain("personne-c");
        assertThat(page.at("/facts/birth/value").asLong()).isEqualTo(-30 * 365);
        assertThat(page.at("/facts/birth/precision").asString()).isEqualTo("year");

        assertThat(postJson(franz, BASE + "/entries/personne-c/publish", "").getStatus()).isEqualTo(200);
        page = read(getPath(visitor, "/api/public/universes/" + UNIVERSE + "/entries/personne-a"));
        assertThat(page.get("html").asString()).contains("href=\"/fiches/personne-c\"");
        JsonNode target = read(getPath(visitor, "/api/public/universes/" + UNIVERSE + "/entries/personne-c"));
        assertThat(target.get("backlinks").get(0).get("id").asString()).isEqualTo("personne-a");
    }

    @Test
    void timelineShowsOnlyPublishedEventsAndTheirTracks() throws Exception {
        importBatch(example().toString());
        Browser visitor = anonymous();
        String timeline = "/api/public/universes/" + UNIVERSE + "/timeline";
        assertThat(read(getPath(visitor, timeline)).get("events").size()).isZero();
        assertThat(getPath(visitor, timeline + "/evenement-a").getStatus()).isEqualTo(404);

        assertThat(postJson(franz, BASE + "/entries/evenement-a/publish", "").getStatus()).isEqualTo(200);
        assertThat(postJson(franz, BASE + "/entries/evenement-b/publish", "").getStatus()).isEqualTo(200);
        JsonNode root = read(getPath(visitor, timeline));
        assertThat(root.get("unit").asString()).isEqualTo("day");
        assertThat(root.at("/events/0/id").asString()).isEqualTo("evenement-a");
        // Lot 1.0 : l'an 12 devient son premier jour, à l'année près.
        assertThat(root.at("/events/0/start/value").asLong()).isEqualTo(12 * 365);
        assertThat(root.at("/events/0/start/precision").asString()).isEqualTo("year");
        assertThat(root.at("/events/0/hasChildren").asBoolean()).isTrue();

        JsonNode sub = read(getPath(visitor, timeline + "/evenement-a"));
        assertThat(sub.get("unit").asString()).isEqualTo("minute");
        assertThat(sub.get("events").size()).isEqualTo(1);
        assertThat(sub.at("/events/0/trackId").asString()).isEqualTo("piste-a");
        // piste-b n'a aucun événement publié : ni elle ni evenement-c (brouillon) ne sortent.
        assertThat(sub.get("tracks").toString()).contains("Action A").doesNotContain("Action B", "piste-b");
        assertThat(sub.toString()).doesNotContain("evenement-c");
        assertThat(sub.at("/events/0/end/value").asLong()).isEqualTo(45);
        assertThat(sub.get("upId").isNull()).isTrue();
        JsonNode child = read(getPath(visitor, "/api/public/universes/" + UNIVERSE + "/entries/evenement-b"));
        assertThat(child.at("/timeline/parentId").asString()).isEqualTo("evenement-a");
        // Unité du parent changée (enfants mis à jour dans le même lot) mais seul le parent republié :
        // l'enfant, exprimé dans l'ancienne unité, est masqué jusqu'à sa propre republication.
        ObjectNode batch = example();
        ((ObjectNode) entry(batch, "evenement-a").get("data")).put("childUnit", "hour");
        ((ObjectNode) entry(batch, "evenement-b").get("data").get("end")).put("value", 16);
        ((ObjectNode) entry(batch, "evenement-b").get("data").get("start")).put("value", 15);
        ((ObjectNode) entry(batch, "evenement-c").get("data").get("start")).put("value", 15);
        importBatch(batch.toString());
        assertThat(postJson(franz, BASE + "/entries/evenement-a/publish", "").getStatus()).isEqualTo(200);
        assertThat(read(getPath(visitor, timeline + "/evenement-a")).get("events").size()).isZero();
        assertThat(read(getPath(visitor, "/api/public/universes/" + UNIVERSE + "/entries/evenement-b"))
            .get("timeline").isNull()).isTrue();
        assertThat(postJson(franz, BASE + "/entries/evenement-b/publish", "").getStatus()).isEqualTo(200);
        sub = read(getPath(visitor, timeline + "/evenement-a"));
        assertThat(sub.get("unit").asString()).isEqualTo("hour");
        assertThat(sub.at("/events/0/end/value").asLong()).isEqualTo(16);
        // Dépublier le seul événement d'une piste la retire de l'instantané.
        assertThat(postJson(franz, BASE + "/entries/evenement-b/unpublish", "").getStatus()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM public_track", Integer.class)).isZero();
        assertThat(read(getPath(visitor, timeline + "/evenement-a")).get("tracks").size()).isZero();
        // Un personnage n'ouvre pas de frise.
        assertThat(postJson(franz, BASE + "/entries/personne-a/publish", "").getStatus()).isEqualTo(200);
        assertThat(getPath(visitor, timeline + "/personne-a").getStatus()).isEqualTo(404);
    }

    @Test
    void eachStoryHasItsOwnTimelineAndTheMainOneStaysLight() throws Exception {
        JsonNode report = importBatch(example11().toString());
        assertThat(report.at("/stories/created").asInt()).isEqualTo(2);
        Browser visitor = anonymous();
        String api = "/api/public/universes/" + UNIVERSE;
        assertThat(read(getPath(visitor, api + "/stories")).size()).isZero();
        assertThat(getPath(visitor, api + "/timeline?story=recit-a").getStatus()).isEqualTo(404);

        assertThat(read(postJson(franz, BASE + "/publish-all", "")).get("published").asInt()).isEqualTo(13);
        // Générale : evenement-d (scène détaillée) n'y figure pas.
        JsonNode main = read(getPath(visitor, api + "/timeline"));
        assertThat(main.get("story").isNull()).isTrue();
        assertThat(main.get("events").toString()).contains("evenement-a").doesNotContain("evenement-d");
        // Récit A : les deux ; recit-b n'a aucun événement publié, il reste privé.
        JsonNode story = read(getPath(visitor, api + "/timeline?story=recit-a"));
        assertThat(story.at("/story/title").asString()).isEqualTo("Récit A");
        assertThat(story.at("/story/entryId").asString()).isEqualTo("chronique-a");
        assertThat(story.get("events").toString()).contains("evenement-a", "evenement-d");
        assertThat(story.at("/events/0/start/value").asLong()).isEqualTo(12 * 365 + 40);
        assertThat(read(getPath(visitor, api + "/stories")).toString()).contains("recit-a").doesNotContain("recit-b");
        assertThat(getPath(visitor, api + "/timeline?story=recit-b").getStatus()).isEqualTo(404);
        // Les sous-frises restent celles de l'événement, quel que soit le récit.
        assertThat(read(getPath(visitor, api + "/timeline/evenement-a")).get("events").size()).isEqualTo(2);
        // La fiche d'un événement hors chronologie générale mène à la frise de son récit.
        assertThat(read(getPath(visitor, api + "/entries/evenement-d")).at("/timeline/storyId").asString())
            .isEqualTo("recit-a");
        // Fiche du récit dépubliée : le récit reste, sans lien.
        assertThat(postJson(franz, BASE + "/entries/chronique-a/unpublish", "").getStatus()).isEqualTo(200);
        assertThat(read(getPath(visitor, api + "/timeline?story=recit-a")).at("/story/entryId").isNull()).isTrue();
        // Réimporter un lot 1.0 (sans récits) ne défait aucun rattachement.
        ObjectNode old = example();
        ((ObjectNode) entry(old, "evenement-a").get("data").get("start")).put("value", 12);
        JsonNode reimport = preview(franz, old.toString());
        assertThat(reimport.get("valid").asBoolean()).isTrue();
        assertThat(reimport.get("changes").toString()).contains("evenement-a");
        importBatch(old.toString());
        assertThat(jdbc.queryForObject("SELECT data -> 'storyIds' ->> 0 FROM entry WHERE id = 'evenement-a'",
            String.class)).isEqualTo("recit-a");
    }

    @Test
    void storiesAreManagedFromTheAdministration() throws Exception {
        importBatch(example().toString());
        assertThat(read(postJson(franz, BASE + "/publish-all", "")).get("published").asInt()).isEqualTo(11);
        JsonNode created = read(postJson(franz, BASE + "/stories", "{\"title\":\"La Nuit du Serment\",\"summary\":\"  \"}"));
        assertThat(created.get("id").asString()).isEqualTo("la-nuit-du-serment");
        assertThat(created.get("summary").isNull()).isTrue();
        assertThat(read(postJson(franz, BASE + "/stories", "{\"title\":\"La nuit du serment\"}")).get("id").asString())
            .isEqualTo("la-nuit-du-serment-2");
        assertThat(postJson(franz, BASE + "/stories", "{\"title\":\" \"}").getStatus()).isEqualTo(422);
        assertThat(postJson(franz, BASE + "/stories", "{\"title\":\"X\",\"entryId\":\"inconnue\"}").getStatus())
            .isEqualTo(422);
        assertThat(putJson(franz, BASE + "/stories/la-nuit-du-serment",
            "{\"title\":\"La Nuit du Serment\",\"summary\":\"Résumé\",\"entryId\":\"principe-a\"}").getStatus())
            .isEqualTo(200);

        String timelines = BASE + "/events/evenement-a/timelines";
        assertThat(putJson(franz, timelines, "{\"inMainTimeline\":false,\"storyIds\":[\"inconnu\"]}").getStatus())
            .isEqualTo(422);
        // Seuls les événements racines : evenement-b est dans la sous-frise de evenement-a.
        assertThat(putJson(franz, BASE + "/events/evenement-b/timelines", "{\"inMainTimeline\":true,\"storyIds\":[]}")
            .getStatus()).isEqualTo(404);
        assertThat(putJson(franz, timelines, "{\"inMainTimeline\":false,\"storyIds\":[\"la-nuit-du-serment\"]}")
            .getStatus()).isEqualTo(200);
        JsonNode board = read(getPath(franz, BASE + "/stories"));
        assertThat(board.get("stories").size()).isEqualTo(2);
        assertThat(board.at("/events/0/storyIds/0").asString()).isEqualTo("la-nuit-du-serment");
        assertThat(read(getPath(franz, BASE + "/entries")).get("entries").toString())
            .contains("\"id\":\"evenement-a\",\"typeId\":\"event\",\"title\":\"Événement A\",\"state\":\"MODIFIED\"");

        // Rien de public avant la publication de l'événement.
        Browser visitor = anonymous();
        String api = "/api/public/universes/" + UNIVERSE;
        assertThat(read(getPath(visitor, api + "/timeline")).get("events").size()).isEqualTo(1);
        assertThat(read(getPath(visitor, api + "/stories")).size()).isZero();
        assertThat(postJson(franz, BASE + "/entries/evenement-a/publish", "").getStatus()).isEqualTo(200);
        assertThat(read(getPath(visitor, api + "/timeline")).get("events").size()).isZero();
        JsonNode story = read(getPath(visitor, api + "/timeline?story=la-nuit-du-serment"));
        assertThat(story.at("/story/summary").asString()).isEqualTo("Résumé");
        assertThat(story.at("/story/entryId").asString()).isEqualTo("principe-a");
        assertThat(story.get("events").size()).isEqualTo(1);
        // La fiche d'un sous-événement garde le récit de sa racine (retour vers la bonne frise).
        assertThat(read(getPath(visitor, api + "/entries/evenement-b")).at("/timeline/storyId").asString())
            .isEqualTo("la-nuit-du-serment");

        // Un autre propriétaire ne voit ni ne modifie rien.
        UUID otherId = UUID.randomUUID();
        jdbc.update("INSERT INTO owner (id, username, password_hash) VALUES (?, 'autre', ?)",
            otherId, passwordEncoder.encode(PASSWORD));
        Browser other = new Browser(mvc, "203.0.113.2");
        other.perform(get("/api/auth/session"));
        assertThat(postJson(other, "/api/auth/login", "{\"username\":\"autre\",\"password\":\"%s\"}".formatted(PASSWORD))
            .getStatus()).isEqualTo(200);
        other.perform(get("/api/auth/session"));
        assertThat(getPath(other, BASE + "/stories").getStatus()).isEqualTo(404);
        assertThat(postJson(other, BASE + "/stories", "{\"title\":\"Intrus\"}").getStatus()).isEqualTo(404);
        assertThat(putJson(other, BASE + "/stories/la-nuit-du-serment", "{\"title\":\"Intrus\"}").getStatus())
            .isEqualTo(404);
        assertThat(other.perform(delete(BASE + "/stories/la-nuit-du-serment")).getResponse().getStatus()).isEqualTo(404);
        assertThat(putJson(other, timelines, "{\"inMainTimeline\":true,\"storyIds\":[]}").getStatus()).isEqualTo(404);
        Browser visitorWithSession = anonymous();
        visitorWithSession.perform(get("/api/auth/session"));
        assertThat(getPath(visitorWithSession, BASE + "/stories").getStatus()).isEqualTo(401);

        // Une retouche du récit reste privée jusqu'à sa publication explicite (ou « Tout publier »).
        assertThat(putJson(franz, BASE + "/stories/la-nuit-du-serment", "{\"title\":\"Serment\"}").getStatus())
            .isEqualTo(200);
        assertThat(postJson(franz, BASE + "/entries/personne-a/publish", "").getStatus()).isEqualTo(200);
        assertThat(postJson(franz, BASE + "/entries/evenement-a/publish", "").getStatus()).isEqualTo(200);
        assertThat(read(getPath(visitor, api + "/stories")).at("/0/title").asString()).isEqualTo("La Nuit du Serment");
        assertThat(read(getPath(franz, BASE + "/stories")).at("/stories/0/state").asString()).isEqualTo("MODIFIED");
        assertThat(postJson(franz, BASE + "/stories/la-nuit-du-serment/publish", "").getStatus()).isEqualTo(200);
        assertThat(read(getPath(visitor, api + "/stories")).at("/0/title").asString()).isEqualTo("Serment");
        assertThat(postJson(franz, BASE + "/stories/la-nuit-du-serment-2/publish", "").getStatus()).isEqualTo(422);

        // Suppression : retirée des événements (travail et site, qui restent publiés) et du site.
        assertThat(franz.perform(delete(BASE + "/stories/la-nuit-du-serment")).getResponse().getStatus()).isEqualTo(200);
        assertThat(getPath(visitor, api + "/timeline?story=la-nuit-du-serment").getStatus()).isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT data -> 'storyIds' FROM entry WHERE id = 'evenement-a'", String.class))
            .isEqualTo("[]");
        assertThat(read(getPath(franz, BASE + "/entries")).get("entries").toString())
            .contains("\"id\":\"evenement-a\",\"typeId\":\"event\",\"title\":\"Événement A\",\"state\":\"PUBLISHED\"");
        assertThat(franz.perform(delete(BASE + "/stories/la-nuit-du-serment")).getResponse().getStatus()).isEqualTo(404);
        // Recréé sous le même identifiant, il ne récupère pas les anciens événements publiés.
        assertThat(read(postJson(franz, BASE + "/stories", "{\"title\":\"Serment\"}")).get("id").asString())
            .isEqualTo("serment");
        assertThat(read(postJson(franz, BASE + "/stories", "{\"title\":\"La Nuit du Serment\"}")).get("id").asString())
            .isEqualTo("la-nuit-du-serment");
        assertThat(postJson(franz, BASE + "/entries/personne-b/publish", "").getStatus()).isEqualTo(200);
        assertThat(getPath(visitor, api + "/timeline?story=la-nuit-du-serment").getStatus()).isEqualTo(404);
    }

    @Test
    void workingChangesStayPrivateUntilRepublished() throws Exception {
        ObjectNode batch = example();
        importBatch(batch.toString());
        JsonNode published = read(postJson(franz, BASE + "/publish-all", ""));
        assertThat(published.get("published").asInt()).isEqualTo(11);

        entry(batch, "principe-a").put("title", "Principe renommé");
        JsonNode report = importBatch(batch.toString());
        assertThat(report.at("/entries/updated").asInt()).isEqualTo(1);

        Browser visitor = anonymous();
        JsonNode page = read(getPath(visitor, "/api/public/universes/" + UNIVERSE + "/entries/principe-a"));
        assertThat(page.get("title").asString()).isEqualTo("Principe A");
        JsonNode list = read(getPath(franz, BASE + "/entries"));
        assertThat(list.get("entries").toString()).contains("\"state\":\"MODIFIED\"");

        // La mention de objet-a vers principe-a suit le titre publié courant, pas le libellé du texte.
        assertThat(postJson(franz, BASE + "/entries/principe-a/publish", "").getStatus()).isEqualTo(200);
        JsonNode object = read(getPath(visitor, "/api/public/universes/" + UNIVERSE + "/entries/objet-a"));
        assertThat(object.get("html").asString()).contains("Principe renommé");

        assertThat(postJson(franz, BASE + "/entries/principe-a/unpublish", "").getStatus()).isEqualTo(200);
        assertThat(getPath(visitor, "/api/public/universes/" + UNIVERSE + "/entries/principe-a").getStatus()).isEqualTo(404);
        object = read(getPath(visitor, "/api/public/universes/" + UNIVERSE + "/entries/objet-a"));
        assertThat(object.get("html").asString()).doesNotContain("principe-a");
    }

    @Test
    void customTypeAppearsOnceItHasPublishedEntries() throws Exception {
        importBatch(example().toString());
        assertThat(postJson(franz, BASE + "/entries/objet-a/publish", "").getStatus()).isEqualTo(200);
        JsonNode portal = read(getPath(anonymous(), "/api/public/universes/" + UNIVERSE));
        assertThat(portal.get("types").get(5).get("label").asString()).isEqualTo("Artefacts");
        assertThat(portal.get("types").get(5).get("count").asInt()).isEqualTo(1);
    }

    // --- Accès ---

    @Test
    void adminRoutesNeedTheOwner() throws Exception {
        Browser visitor = anonymous();
        visitor.perform(get("/api/auth/session"));
        assertThat(getPath(visitor, BASE + "/entries").getStatus()).isEqualTo(401);
        assertThat(getPath(visitor, BASE + "/export").getStatus()).isEqualTo(401);
        assertThat(postJson(visitor, BASE + "/import/preview", example().toString()).getStatus()).isEqualTo(401);
    }

    @Test
    void anotherOwnerCannotReachThisUniverse() throws Exception {
        importBatch(example().toString());
        UUID otherId = UUID.randomUUID();
        jdbc.update("INSERT INTO owner (id, username, password_hash) VALUES (?, 'autre', ?)",
            otherId, passwordEncoder.encode(PASSWORD));
        jdbc.update("INSERT INTO universe (id, owner_id, title) VALUES ('autre-univers', ?, 'Autre')", otherId);

        Browser other = new Browser(mvc, "203.0.113.2");
        other.perform(get("/api/auth/session"));
        assertThat(postJson(other, "/api/auth/login", "{\"username\":\"autre\",\"password\":\"%s\"}".formatted(PASSWORD))
            .getStatus()).isEqualTo(200);
        other.perform(get("/api/auth/session"));

        assertThat(read(getPath(other, "/api/admin/universes")).toString()).contains("autre-univers")
            .doesNotContain(UNIVERSE);
        assertThat(getPath(other, BASE + "/entries").getStatus()).isEqualTo(404);
        assertThat(getPath(other, BASE + "/entries/personne-a").getStatus()).isEqualTo(404);
        assertThat(getPath(other, BASE + "/export").getStatus()).isEqualTo(404);
        assertThat(postJson(other, BASE + "/import/preview", example().toString()).getStatus()).isEqualTo(404);
        assertThat(postJson(other, BASE + "/import?revision=1", example().toString()).getStatus()).isEqualTo(404);
        assertThat(postJson(other, BASE + "/entries/personne-a/publish", "").getStatus()).isEqualTo(404);
        assertThat(postJson(other, BASE + "/publish-all", "").getStatus()).isEqualTo(404);
        assertThat(postJson(franz, BASE + "/entries/personne-a/publish", "").getStatus()).isEqualTo(200);
        assertThat(postJson(other, BASE + "/entries/personne-a/unpublish", "").getStatus()).isEqualTo(404);
        assertThat(getPath(anonymous(), "/api/public/universes/" + UNIVERSE + "/entries/personne-a").getStatus())
            .isEqualTo(200);

        // Un lot visant l'univers de Franz depuis le sien est refusé (pas de changement d'univers par l'import).
        ObjectNode batch = example();
        JsonNode report = read(postJson(other, "/api/admin/universes/autre-univers/import/preview", batch.toString()));
        assertThat(report.get("valid").asBoolean()).isFalse();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM public_entry", Integer.class)).isEqualTo(1);
    }

    // --- Cas limites ---

    @Test
    void exportFollowsTheNormativeSchema() throws Exception {
        importBatch(example().toString());
        JsonNode export = read(getPath(franz, BASE + "/export"));
        assertThat(schema.validate(export)).isEmpty();
    }

    @Test
    void anEntryCannotChangeTypeAndIdsAreUniqueInABatch() throws Exception {
        ObjectNode batch = example();
        importBatch(batch.toString());
        ObjectNode moved = entry(batch, "principe-a");
        moved.put("typeId", "people");
        ((ArrayNode) batch.get("entries")).add(moved.deepCopy());
        JsonNode report = preview(franz, batch.toString());
        assertThat(report.get("errors").toString()).contains("ne change pas de type").contains("Identifiant en double");
    }

    @Test
    void invalidBatchAtConfirmationIs422AndWritesNothing() throws Exception {
        ObjectNode batch = example();
        entry(batch, "personne-a").put("bodyMarkdown", "[[fiche:inconnue]]");
        long revision = jdbc.queryForObject("SELECT revision FROM universe", Long.class);
        MockHttpServletResponse response = postJson(franz, BASE + "/import?revision=" + revision, batch.toString());
        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(read(response).get("valid").asBoolean()).isFalse();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM entry", Integer.class)).isZero();
    }

    @Test
    void tooLargeBodyIs413() throws Exception {
        String huge = "{\"pad\":\"" + "x".repeat(5 * 1024 * 1024) + "\"}";
        assertThat(postJson(franz, BASE + "/import/preview", huge).getStatus()).isEqualTo(413);
    }

    @Test
    void nulCharactersAreRefusedAtPreview() throws Exception {
        ObjectNode batch = example();
        entry(batch, "personne-a").put("title", "Personne\u0000A");
        JsonNode report = preview(franz, batch.toString());
        assertThat(report.get("valid").asBoolean()).isFalse();
        assertThat(report.get("errors").get(0).get("path").asString()).isEqualTo("$.entries[0].title");
    }

    @Test
    void mentionInsideALinkNeverRevealsAnUnpublishedId() throws Exception {
        ObjectNode batch = example();
        entry(batch, "personne-a").put("bodyMarkdown", "[voir [[fiche:personne-c]]](https://exemple.fr)");
        importBatch(batch.toString());
        assertThat(postJson(franz, BASE + "/entries/personne-a/publish", "").getStatus()).isEqualTo(200);
        JsonNode page = read(getPath(anonymous(), "/api/public/universes/" + UNIVERSE + "/entries/personne-a"));
        assertThat(page.get("html").asString()).doesNotContain("personne-c");
        assertThat(jdbc.queryForObject("SELECT excerpt FROM public_entry", String.class)).doesNotContain("personne-c");
    }

    @Test
    void anyWorkingWriteMakesAnOlderPreviewStale() throws Exception {
        long before = jdbc.queryForObject("SELECT revision FROM universe", Long.class);
        jdbc.update("INSERT INTO entry_type (universe_id, id, label) VALUES (?, 'autre', 'Autre')", UNIVERSE);
        assertThat(jdbc.queryForObject("SELECT revision FROM universe", Long.class)).isGreaterThan(before);
    }
}
