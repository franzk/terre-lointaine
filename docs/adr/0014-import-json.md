# ADR 0014 : Import JSON de masse

- Statut : accepté
- Date : 2026-12-05
- Tranché par : Franz

## Contexte

Les fiches sont préparées hors de l'application (par exemple avec ChatGPT).

## Décision

Import d'un fichier JSON validé par JSON Schema (`import.schema.json`), avec aperçu puis confirmation. Limite : 1000 fiches par import. Les médias sont ignorés avec un avertissement.

## Conséquences

Le contrat JSON est un format public stable : le faire évoluer demande une nouvelle version du schéma.
