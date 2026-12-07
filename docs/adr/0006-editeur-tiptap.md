# ADR 0006 : Éditeur de texte riche Tiptap

- Statut : accepté
- Date : 2026-12-04
- Tranché par : Franz

## Contexte

La saisie des fiches demande un éditeur riche avec mentions entre fiches.

## Décision

Tiptap côté administration. Côté API, le texte est stocké en Markdown (CommonMark avec nœud de mention) et assaini (OWASP HTML Sanitizer) au rendu. Le format Markdown est un choix de l'agent.

## Conséquences

Pas encore intégré au front (lot de saisie manuelle à venir). L'import JSON utilise déjà ce format.
