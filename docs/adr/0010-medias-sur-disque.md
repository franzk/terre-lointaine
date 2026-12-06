# ADR 0010 : Médias sur le disque du VPS

- Statut : accepté
- Date : 2026-12-04
- Tranché par : Franz (disque), agent (Nginx)

## Contexte

Pas besoin de stockage objet pour un seul univers.

## Décision

Fichiers dans `TL_MEDIA_PATH` ; les médias publics sont servis par un Nginx dédié en lecture seule (`tl-media`).

## Conséquences

Sauvegardés avec la base par `backup.sh`. Non indexables tant que le site est verrouillé.
