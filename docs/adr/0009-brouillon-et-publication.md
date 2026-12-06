# ADR 0009 : État de travail privé et instantané public

- Statut : accepté
- Date : 2026-12-05
- Tranché par : Agent (d'après la spécification)

## Contexte

Le propriétaire doit pouvoir travailler sans exposer ses brouillons.

## Décision

Deux jeux de tables : l'état de travail (modifiable, privé) et les tables `public_*`, copiées lors d'une publication explicite. `/api/public/**` ne lit que les tables `public_*`, via des projections filtrées.

## Conséquences

Une relation n'est publique que si ses deux extrémités sont publiées. Chaque écriture de l'état de travail avance la révision de l'univers (aperçu d'import périmé → 409).
