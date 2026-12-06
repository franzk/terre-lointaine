# ADR 0016 : Processus de développement « full IA »

- Statut : accepté
- Date : 2026-12-06
- Tranché par : Franz (mise à jour de `docs/` par la skill `pr` : Franz, 2026-12-06)

## Contexte

Franz ne relit pas le code et recette depuis son mobile.

## Décision

Une PR par sujet ; l'agent la relit (revues bugs, sécurité, architecture sur le diff, voir la skill `pr`), la fusionne quand la CI est verte ; déploiement automatique à chaque fusion sur `main`, puis recette par Franz.

## Conséquences

Les revues sont le seul contrôle avant la production. Toute PR qui change un choix technique met à jour ce dossier.
