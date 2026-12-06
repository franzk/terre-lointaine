# ADR 0003 : PostgreSQL 19

- Statut : accepté
- Date : 2026-12-06
- Tranché par : Franz

## Contexte

Données relationnelles (fiches, filiations, chronologies) avec des parties souples (`data` JSON).

## Décision

PostgreSQL 19 (image `postgres:19-alpine`), JSONB pour les champs propres à chaque type de fiche.

## Conséquences

Volume monté sur `/var/lib/postgresql` (convention depuis PostgreSQL 18).
