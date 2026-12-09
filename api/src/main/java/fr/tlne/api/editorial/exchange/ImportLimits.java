package fr.tlne.api.editorial.exchange;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/**
 * Bornes techniques d'un lot, vérifiées avant le schéma : nombre d'objets, taille des contenus,
 * entiers stockables en base, caractère NUL (refusé par PostgreSQL). Elles évitent qu'un lot aberrant
 * passe l'aperçu puis échoue à l'écriture, ou épuise la mémoire du serveur.
 */
final class ImportLimits {

    static final int MAX_ENTRIES = 1000;
    static final int MAX_OTHER_ITEMS = 5000;
    static final int MAX_TREE_MEMBERS = 5000;
    static final int MAX_BODY_CHARS = 200_000;

    private ImportLimits() {}

    static List<ImportIssue> check(JsonNode root) {
        List<ImportIssue> errors = new ArrayList<>();
        if (!root.isObject()) return errors;
        for (String collection : List.of("types", "entries", "parentages", "unions", "trees", "tracks", "stories", "maps")) {
            JsonNode array = root.get(collection);
            int max = "entries".equals(collection) ? MAX_ENTRIES : MAX_OTHER_ITEMS;
            if (array != null && array.isArray() && array.size() > max) {
                errors.add(new ImportIssue("$." + collection, null, "Trop d'objets dans « " + collection + " » : "
                    + array.size() + " (maximum " + max + " par lot). Découper le lot."));
            }
        }
        if (!errors.isEmpty()) return errors;
        each(root, "entries", (path, entry) -> {
            JsonNode body = entry.get("bodyMarkdown");
            if (body != null && body.isString() && body.asString().length() > MAX_BODY_CHARS) {
                errors.add(new ImportIssue(path + ".bodyMarkdown", null,
                    "Contenu trop long (" + MAX_BODY_CHARS + " caractères maximum)."));
            }
        });
        each(root, "trees", (path, tree) -> {
            JsonNode members = tree.get("characterIds");
            if (members != null && members.isArray() && members.size() > MAX_TREE_MEMBERS) {
                errors.add(new ImportIssue(path + ".characterIds", null,
                    "Trop de personnages dans l'arbre (" + MAX_TREE_MEMBERS + " maximum)."));
            }
        });
        for (String collection : List.of("tracks", "stories")) {
            each(root, collection, (path, item) -> {
                JsonNode order = item.get("order");
                if (order != null && order.isNumber() && !order.canConvertToInt()) {
                    errors.add(new ImportIssue(path + ".order", null, "Ordre trop grand."));
                }
            });
        }
        findNul(root, "$", errors);
        return errors;
    }

    private interface ItemCheck {
        void check(String path, JsonNode item);
    }

    private static void each(JsonNode root, String collection, ItemCheck check) {
        JsonNode array = root.get(collection);
        if (array == null || !array.isArray()) return;
        for (int i = 0; i < array.size(); i++) check.check("$." + collection + "[" + i + "]", array.get(i));
    }

    /** Le caractère NUL est accepté par JSON mais refusé par PostgreSQL (text et jsonb). */
    private static void findNul(JsonNode node, String path, List<ImportIssue> errors) {
        if (errors.size() >= ImportReport.MAX_LISTED_ERRORS) return;
        if (node.isString()) {
            if (node.asString().indexOf('\0') >= 0) {
                errors.add(new ImportIssue(path, null, "Caractère nul (\\u0000) interdit."));
            }
        } else if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) findNul(node.get(i), path + "[" + i + "]", errors);
        } else if (node.isObject()) {
            for (Map.Entry<String, JsonNode> field : node.properties()) {
                if (field.getKey().indexOf('\0') >= 0) {
                    errors.add(new ImportIssue(path, null, "Caractère nul (\\u0000) interdit."));
                }
                findNul(field.getValue(), path + "." + field.getKey(), errors);
            }
        }
    }
}
