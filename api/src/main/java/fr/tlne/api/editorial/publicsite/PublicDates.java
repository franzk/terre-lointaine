package fr.tlne.api.editorial.publicsite;

import java.util.Set;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/** Projection publique des dates du contrat : seuls value, approximate, label et precision en sortent. */
final class PublicDates {

    static final Set<String> UNITS = Set.of("year", "day", "hour", "minute");

    private PublicDates() {}

    /** Date publique d'un champ, ou null si absente ou mal formée. */
    static ObjectNode date(JsonNode data, String field) {
        JsonNode date = data.get(field);
        if (date == null || !date.isObject() || !date.path("value").isIntegralNumber()) return null;
        ObjectNode out = JsonNodeFactory.instance.objectNode();
        out.put("value", date.get("value").asLong());
        out.put("approximate", date.path("approximate").asBoolean(false));
        if (date.path("label").isString()) out.put("label", date.get("label").asString());
        if (date.path("precision").isString() && "year".equals(date.get("precision").asString())) out.put("precision", "year");
        return out;
    }

    /** Champ texte, ou null. */
    static String text(JsonNode data, String field) {
        JsonNode node = data.get(field);
        return node == null || !node.isString() ? null : node.asString();
    }

    /** Unité de l'axe des enfants, year si absente ou hors contrat. */
    static String childUnit(JsonNode data) {
        String unit = text(data, "childUnit");
        return unit != null && UNITS.contains(unit) ? unit : "year";
    }
}
