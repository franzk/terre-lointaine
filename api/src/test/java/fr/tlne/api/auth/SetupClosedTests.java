package fr.tlne.api.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import fr.tlne.api.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Sans jeton configuré (ou jeton trop court), l'installation est fermée. */
@SpringBootTest(properties = "tl.setup-token=trop-court")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SetupClosedTests {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @Test
    void setupIsClosedWithoutAUsableToken() throws Exception {
        Browser visitor = new Browser(mvc, "203.0.113.10");
        String json = visitor.perform(get("/api/auth/session")).getResponse().getContentAsString();
        assertThat(json).contains("\"setupAvailable\":false");

        int status = visitor.perform(post("/api/auth/setup")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"token":"trop-court","username":"franz","password":"un mot de passe solide"}"""))
            .getResponse().getStatus();
        assertThat(status).isEqualTo(409);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM owner", Integer.class)).isZero();
    }
}
