package fr.tlne.api.editorial;

/**
 * Chemins du front écrits par l'API dans le HTML des fiches (liens des mentions).
 * Miroir de front/app/utils/editorial.ts (entryPath) et des pages /admin/fiches : à changer ensemble.
 */
public final class FrontRoutes {

    private FrontRoutes() {}

    public static String publicEntry(String id) {
        return "/fiches/" + id;
    }

    public static String adminEntry(String id) {
        return "/admin/fiches/" + id;
    }
}
