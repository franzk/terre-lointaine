package fr.tlne.api.editorial;

/**
 * Bornes du contrat partagées par l'import et l'administration. Les mêmes valeurs figurent dans
 * import.schema.json et dans les contraintes SQL (V3, V5), qui ne peuvent pas référencer ce code.
 */
public final class ContractLimits {

    /** Titre d'un récit (même borne que les autres titres dans le schéma et les CHECK SQL). */
    public static final int MAX_TITLE = 300;
    /** Plus grand entier exact côté navigateur (2^53 − 1) : au-delà, une date ne s'afficherait pas fidèlement. */
    public static final long MAX_DATE = 9007199254740991L;
    public static final int MAX_STORY_SUMMARY = 2000;
    public static final int MAX_STORIES_PER_UNIVERSE = 200;
    public static final int MAX_STORIES_PER_EVENT = 100;

    private ContractLimits() {}
}
