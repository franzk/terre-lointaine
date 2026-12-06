# ADR 0013 : Site verrouillé par un mot de passe global jusqu'au lancement

- Statut : accepté
- Date : 2026-12-06
- Tranché par : Franz

## Contexte

L'univers ne doit pas être visible avant le lancement.

## Décision

Le front exige un mot de passe global (`TL_SITE_PASSWORD`, n'importe quel identifiant) tant que `TL_SITE_LOCKED` vaut `true` (transmis au front en `NUXT_SITE_PASSWORD` et `NUXT_SITE_LOCKED`). Désactivé en développement.

## Conséquences

Ouvrir le site = passer `TL_SITE_LOCKED=false` et retirer le `noindex` des médias.
