# ADR 0001 : Monorepo public, sans secret ni contenu d'univers

- Statut : accepté
- Date : 2026-12-04
- Tranché par : Franz

## Contexte

Le code doit pouvoir être montré (projet vitrine « full IA »), mais l'univers reste privé.

## Décision

Un seul dépôt public (`api/`, `front/`, `deploy/`, `dev/`). Aucun secret (secrets GitHub et `.env` du serveur) ni contenu d'univers n'y entre.

## Conséquences

Les données réelles ne vivent qu'en base et sur le disque du VPS. Les exemples de test sont fictifs.
