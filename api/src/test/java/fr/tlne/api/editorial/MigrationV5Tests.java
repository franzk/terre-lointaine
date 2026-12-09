package fr.tlne.api.editorial;

import static org.assertj.core.api.Assertions.assertThat;

import fr.tlne.api.TestcontainersConfiguration;
import java.sql.Connection;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * Migration V5 sur des données V4 : dates absolues en jours (×365, à l'année près), champs des récits
 * ajoutés, sous-frises intactes, état de travail et instantané public toujours identiques (rien ne
 * repasse en « modifié »). Schéma à part, pour partir d'une base en V4.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MigrationV5Tests {

    private static final String SCHEMA = "migration_v5";

    @Autowired DataSource dataSource;

    private Flyway flyway(String target) {
        return Flyway.configure().dataSource(dataSource).schemas(SCHEMA).locations("classpath:db/migration")
            .target(target).cleanDisabled(false).load();
    }

    @Test
    void absoluteYearsBecomeDaysAndPublishedEntriesStayPublished() throws Exception {
        flyway("4").clean();
        flyway("4").migrate();
        try {
            migrateAndCheck();
        } finally {
            flyway("latest").clean();
        }
    }

    private void migrateAndCheck() throws Exception {
        // Une connexion dédiée sur le schéma de test : les déclencheurs (V3) n'y qualifient pas leurs tables.
        try (Connection connection = dataSource.getConnection()) {
            connection.createStatement().execute("SET search_path TO " + SCHEMA);
            try {
                check(new JdbcTemplate(new SingleConnectionDataSource(connection, true)));
            } finally {
                connection.createStatement().execute("RESET search_path");
            }
        }
    }

    private void check(JdbcTemplate jdbc) {
        String t = SCHEMA + ".";
        jdbc.update("INSERT INTO " + t + "owner (id, username, password_hash) VALUES (gen_random_uuid(), 'f', 'x')");
        jdbc.update("INSERT INTO " + t + "universe (id, owner_id, title) SELECT 'u', id, 'U' FROM " + t + "owner");
        jdbc.update("INSERT INTO " + t + "entry (universe_id, id, type_id, title, body_markdown, data) VALUES "
            + "('u', 'a', 'event', 'A', '', '{\"parentId\":null,\"start\":{\"value\":-12,\"approximate\":true},"
            + "\"end\":{\"value\":3,\"approximate\":false},\"childUnit\":\"day\",\"trackId\":null}'),"
            + "('u', 'b', 'event', 'B', '', '{\"parentId\":\"a\",\"start\":{\"value\":2,\"approximate\":false},"
            + "\"end\":null,\"childUnit\":\"minute\",\"trackId\":null}'),"
            + "('u', 'n', 'event', 'N', '', '{\"parentId\":null,\"start\":null,\"end\":null,\"childUnit\":\"year\",\"trackId\":null}'),"
            + "('u', 'c', 'character', 'C', '', '{\"birth\":{\"value\":-30,\"approximate\":true,\"label\":\"x\"},\"death\":null}'),"
            + "('u', 'p', 'place', 'P', '', '{\"parentId\":null,\"marker\":null}')");
        jdbc.update("INSERT INTO " + t + "public_entry (universe_id, id, type_id, title, body_markdown, data, excerpt) "
            + "SELECT universe_id, id, type_id, title, body_markdown, data, '' FROM " + t + "entry");

        flyway("latest").migrate();

        String a = jdbc.queryForObject("SELECT data::text FROM " + t + "entry WHERE id = 'a'", String.class);
        assertThat(a).contains("\"start\": {\"value\": -4380, \"precision\": \"year\", \"approximate\": true}")
            .contains("\"end\": {\"value\": 1095, \"precision\": \"year\"")
            .contains("\"storyIds\": []").contains("\"inMainTimeline\": true");
        assertThat(jdbc.queryForObject("SELECT data -> 'start' ->> 'value' FROM " + t + "entry WHERE id = 'b'", String.class))
            .isEqualTo("2");
        assertThat(jdbc.queryForObject("SELECT data -> 'start' FROM " + t + "entry WHERE id = 'n'", String.class))
            .isEqualTo("null");
        assertThat(jdbc.queryForObject("SELECT data -> 'birth' ->> 'value' FROM " + t + "entry WHERE id = 'c'", String.class))
            .isEqualTo("-10950");
        assertThat(jdbc.queryForObject("SELECT data::text FROM " + t + "entry WHERE id = 'p'", String.class))
            .doesNotContain("storyIds");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + t + "entry e JOIN " + t + "public_entry p "
            + "USING (universe_id, id) WHERE e.data IS DISTINCT FROM p.data", Integer.class)).isZero();
    }
}
