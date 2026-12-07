# ADR 0008 : Authentification par session et mot de passe seul

- Statut : accepté
- Date : 2026-12-05
- Tranché par : Franz (principe), agent (détails)

## Contexte

Un seul utilisateur, le propriétaire ; pas besoin de comptes multiples ni de passkey.

## Décision

Spring Security, session en cookie (`TL_SESSION`, Spring Session JDBC, 30 jours glissants), CSRF par jeton, mot de passe seul hashé en BCrypt. Détails de l'agent : page d'installation protégée par `TL_SETUP_TOKEN`, limitation des tentatives avec appareils connus (cookie `TL_DEVICE`), nombre de calculs BCrypt simultanés borné.

## Conséquences

Pas de passkey ni de 2FA. Un futur changement de mot de passe doit invalider les autres sessions et appareils connus.
