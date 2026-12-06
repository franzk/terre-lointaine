# ADR 0012 : Sauvegardes sur le VPS et export

- Statut : accepté
- Date : 2026-12-04
- Tranché par : Franz

## Contexte

Éviter un service de stockage externe payant.

## Décision

`deploy/scripts/backup.sh` : dump PostgreSQL et archive des médias, conservés sur le VPS (14 jours par défaut). Filet de sécurité : export JSON des fiches depuis l'administration (sauvegarde complète en ZIP prévue plus tard).

## Conséquences

Une perte du VPS fait perdre les sauvegardes : Franz doit télécharger l'export régulièrement.
