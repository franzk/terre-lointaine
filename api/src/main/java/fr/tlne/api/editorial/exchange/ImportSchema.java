package fr.tlne.api.editorial.exchange;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Schéma normatif du contrat d'import (JSON Schema 2020-12), copié tel quel de la spécification. */
@Component
public class ImportSchema {

    private final Schema schema;

    public ImportSchema() {
        try (InputStream in = getClass().getResourceAsStream("/import/import.schema.json")) {
            if (in == null) throw new IllegalStateException("import.schema.json introuvable");
            schema = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                .getSchema(in, InputFormat.JSON);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public List<ImportIssue> validate(JsonNode document) {
        List<Error> errors = schema.validate(document,
            context -> context.executionConfig(config -> config.locale(Locale.FRENCH)));
        return errors.stream()
            .map(e -> new ImportIssue(toJsonPath(e.getInstanceLocation().toString()), null, e.getMessage()))
            .distinct()
            .toList();
    }

    /** Pointeur JSON (/entries/0/title) → chemin des autres messages de l'aperçu ($.entries[0].title). */
    static String toJsonPath(String pointer) {
        StringBuilder path = new StringBuilder("$");
        if (pointer == null || pointer.isEmpty() || pointer.equals("/")) return path.toString();
        String trimmed = pointer.startsWith("/") ? pointer.substring(1) : pointer;
        for (String segment : trimmed.split("/", -1)) {
            String name = segment.replace("~1", "/").replace("~0", "~");
            if (name.matches("\\d+")) path.append('[').append(name).append(']');
            else path.append('.').append(name);
        }
        return path.toString();
    }
}
