# ADR 0011 : VPS IONOS partagé derrière ka-proxy, domaine tlne.fr

- Statut : accepté
- Date : 2026-12-04
- Tranché par : Franz

## Contexte

Franz dispose déjà d'un VPS M IONOS et de son reverse proxy ka-proxy.

## Décision

Docker Compose sur le VPS, cloisonnement maximal (réseau interne `tl-internal`, aucun port publié, conteneurs en lecture seule sans capacités, limites mémoire/CPU). Seuls `tl-front` et `tl-media` rejoignent le réseau de ka-proxy, qui gère TLS avec Let's Encrypt (choix de Franz le 2026-12-06). Domaine tlne.fr (DNS IONOS).

## Conséquences

Images construites par GitHub Actions et publiées sur GHCR ; le VPS ne compile rien.
