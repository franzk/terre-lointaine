package fr.tlne.api.editorial;

/**
 * Référentiel temporel du contrat (ADR 0018) : dates absolues en jours entiers depuis le premier jour de
 * l'an 0, année fixe de 365 jours. Même valeur dans la migration V5 et côté front (utils/editorial.ts).
 */
public final class ContractTime {

    public static final long DAYS_PER_YEAR = 365;

    private ContractTime() {}
}
