package fr.tlne.api.editorial.exchange;

/**
 * Erreur ou avertissement de l'aperçu. path est le chemin JSON dans le lot ($.entries[3].title),
 * ou null pour un objet déjà enregistré que le lot rend incohérent ; objectId identifie l'objet.
 */
public record ImportIssue(String path, String objectId, String message) {}
