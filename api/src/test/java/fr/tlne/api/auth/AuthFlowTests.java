package fr.tlne.api.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import fr.tlne.api.TestcontainersConfiguration;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "tl.setup-token=" + AuthFlowTests.TOKEN)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthFlowTests {

    static final String TOKEN = "jeton-de-test-suffisamment-long";
    static final String PASSWORD = "un mot de passe solide";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired LoginThrottle throttle;

    @BeforeEach
    void emptyDatabase() {
        jdbc.execute("DELETE FROM spring_session");
        jdbc.execute("DELETE FROM known_device");
        jdbc.execute("DELETE FROM universe");
        jdbc.execute("DELETE FROM owner");
        throttle.reset();
    }

    private Browser browser(String ip) throws Exception {
        Browser browser = new Browser(mvc, ip);
        browser.perform(get("/api/auth/session"));
        return browser;
    }

    private static MockHttpServletResponse post(Browser browser, String path, String json) throws Exception {
        return browser.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
            .contentType(MediaType.APPLICATION_JSON)
            .content(json)).getResponse();
    }

    private static String setupBody(String token, String username, String password) {
        return """
            {"token":"%s","username":"%s","password":"%s"}""".formatted(token, username, password);
    }

    private static String loginBody(String username, String password) {
        return """
            {"username":"%s","password":"%s"}""".formatted(username, password);
    }

    private static String sessionJson(Browser browser) throws Exception {
        return browser.perform(get("/api/auth/session")).getResponse().getContentAsString();
    }

    private Browser installed() throws Exception {
        Browser franz = browser("203.0.113.1");
        assertThat(post(franz, "/api/auth/setup", setupBody(TOKEN, "franz", PASSWORD)).getStatus()).isEqualTo(200);
        return franz;
    }

    @Test
    void anonymousSessionOffersSetupAndIssuesTheCsrfCookie() throws Exception {
        Browser visitor = new Browser(mvc, "203.0.113.9");
        String json = sessionJson(visitor);
        assertThat(json).contains("\"authenticated\":false").contains("\"setupAvailable\":true");
        assertThat(visitor.cookie("XSRF-TOKEN")).isNotBlank();
        assertThat(visitor.cookie("TL_SESSION")).isNull();
    }

    @Test
    void publicRoutesDoNotSetCookies() throws Exception {
        MockHttpServletResponse response = mvc.perform(get("/api/public/status")).andReturn().getResponse();
        assertThat(response.getCookies()).isEmpty();
    }

    @Test
    void setupRejectsAWrongToken() throws Exception {
        Browser visitor = browser("203.0.113.2");
        assertThat(post(visitor, "/api/auth/setup", setupBody("mauvais-jeton-mauvais-jeton", "franz", PASSWORD)).getStatus())
            .isEqualTo(401);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM owner", Integer.class)).isZero();
    }

    @Test
    void setupRejectsWeakOrOverlongPasswords() throws Exception {
        Browser visitor = browser("203.0.113.2");
        assertThat(post(visitor, "/api/auth/setup", setupBody(TOKEN, "franz", "court")).getStatus()).isEqualTo(400);
        // 37 « é » = 74 octets : au-delà de la limite de BCrypt.
        assertThat(post(visitor, "/api/auth/setup", setupBody(TOKEN, "franz", "é".repeat(37))).getStatus()).isEqualTo(400);
        assertThat(post(visitor, "/api/auth/setup", setupBody(TOKEN, "a b", PASSWORD)).getStatus()).isEqualTo(400);
    }

    @Test
    void writesWithoutTheCsrfHeaderAreRejected() throws Exception {
        Browser attacker = browser("203.0.113.3");
        attacker.sendCsrfHeader = false;
        assertThat(post(attacker, "/api/auth/setup", setupBody(TOKEN, "franz", PASSWORD)).getStatus()).isEqualTo(403);
        assertThat(post(attacker, "/api/auth/login", loginBody("franz", PASSWORD)).getStatus()).isEqualTo(403);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM owner", Integer.class)).isZero();

        Browser franz = installed();
        franz.sendCsrfHeader = false;
        assertThat(post(franz, "/api/auth/logout", "").getStatus()).isEqualTo(403);
        assertThat(sessionJson(franz)).contains("\"authenticated\":true");
    }

    @Test
    void setupCreatesTheAccountSignsInAndThenCloses() throws Exception {
        Browser franz = installed();

        Cookie session = franz.cookies.get("TL_SESSION");
        assertThat(session).isNotNull();
        assertThat(session.isHttpOnly()).isTrue();
        assertThat(session.getSecure()).isTrue();
        assertThat(franz.cookies.get("TL_DEVICE")).isNotNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM spring_session", Integer.class)).isEqualTo(1);

        String hash = jdbc.queryForObject("SELECT password_hash FROM owner", String.class);
        assertThat(hash).startsWith("{bcrypt}").doesNotContain(PASSWORD);

        assertThat(sessionJson(franz)).contains("\"authenticated\":true").contains("\"username\":\"franz\"");
        assertThat(franz.perform(get("/api/admin/anything")).getResponse().getStatus()).isEqualTo(404);

        Browser intruder = browser("198.51.100.7");
        assertThat(post(intruder, "/api/auth/setup", setupBody(TOKEN, "intrus", PASSWORD)).getStatus()).isEqualTo(409);
        assertThat(sessionJson(intruder)).contains("\"setupAvailable\":false");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM owner", Integer.class)).isEqualTo(1);
    }

    @Test
    void loginRenewsTheSessionThenLogoutEndsIt() throws Exception {
        Browser first = installed();
        String oldSession = first.cookie("TL_SESSION");

        Browser franz = browser("203.0.113.4");
        assertThat(post(franz, "/api/auth/login", loginBody("franz", "pas le bon mot de passe")).getStatus()).isEqualTo(401);
        assertThat(post(franz, "/api/auth/login", loginBody("inconnu", PASSWORD)).getStatus()).isEqualTo(401);

        // Fixation de session : on se connecte en portant déjà une session existante.
        franz.cookies.put("TL_SESSION", new Cookie("TL_SESSION", oldSession));
        assertThat(post(franz, "/api/auth/login", loginBody("franz", PASSWORD)).getStatus()).isEqualTo(200);
        assertThat(franz.cookie("TL_SESSION")).isNotNull().isNotEqualTo(oldSession);

        // Jeton CSRF renouvelé : l'ancien cookie est effacé, le front en redemande un.
        assertThat(franz.cookie("XSRF-TOKEN")).isNull();

        sessionJson(franz);
        String loggedIn = franz.cookie("TL_SESSION");
        assertThat(post(franz, "/api/auth/logout", "").getStatus()).isEqualTo(204);

        Browser replay = new Browser(mvc, "203.0.113.4");
        replay.cookies.put("TL_SESSION", new Cookie("TL_SESSION", loggedIn));
        assertThat(sessionJson(replay)).contains("\"authenticated\":false");
        assertThat(replay.perform(get("/api/admin/anything")).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void anAddressIsBlockedAfterTooManyAttemptsButOthersAreNot() throws Exception {
        installed();
        Browser attacker = browser("198.51.100.66");
        for (int i = 0; i < LoginThrottle.MAX_PER_IP; i++) {
            assertThat(post(attacker, "/api/auth/login", loginBody("franz", "essai-" + i + "-xxxxxxxx")).getStatus())
                .isEqualTo(401);
        }
        assertThat(post(attacker, "/api/auth/login", loginBody("franz", PASSWORD)).getStatus()).isEqualTo(429);

        Browser franz = browser("203.0.113.5");
        assertThat(post(franz, "/api/auth/login", loginBody("franz", PASSWORD)).getStatus()).isEqualTo(200);
    }

    @Test
    void aKnownDeviceStillSignsInWhenTheGlobalCapIsReached() throws Exception {
        Browser franz = installed();
        sessionJson(franz);
        assertThat(post(franz, "/api/auth/logout", "").getStatus()).isEqualTo(204);
        sessionJson(franz);

        for (int i = 0; i < LoginThrottle.MAX_GLOBAL; i++) {
            assertThat(throttle.tryAcquire("192.0.2." + (i % 250) + "-" + i, false)).isNotNull();
        }
        Browser stranger = browser("198.51.100.200");
        assertThat(post(stranger, "/api/auth/login", loginBody("franz", PASSWORD)).getStatus()).isEqualTo(429);
        assertThat(post(franz, "/api/auth/login", loginBody("franz", PASSWORD)).getStatus()).isEqualTo(200);
    }
}
