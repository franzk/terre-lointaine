# ADR 0004 : Un seul front Nuxt SSR pour le public et l'administration

- Statut : accepté
- Date : 2026-12-04
- Tranché par : Franz

## Contexte

Le site public doit être bien référencé ; l'administration est réservée au propriétaire.

## Décision

Une application Nuxt 4 en SSR sert le site public et `/admin`. Elle relaie `/api/**` vers Spring : le navigateur ne parle qu'à un seul domaine.

## Conséquences

Pas de CORS. Les garde-fous côté front (middleware admin) ne sont qu'un confort : l'API vérifie chaque accès.
