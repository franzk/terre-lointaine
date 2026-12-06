# Consignes pour Claude

Le propriétaire (Franz) ne relit pas le code lui-même : Claude ouvre une PR par sujet, la relit,
la fusionne quand la CI est verte, puis le déploiement part automatiquement de `main`.

## Revues obligatoires

Avant chaque commit poussé et chaque fusion, appliquer la skill `revue`
(`.claude/skills/revue/SKILL.md`) : trois revues bugs, sécurité, architecture, limitées au diff.

## Conventions de l'administration

- Endpoints d'administration sous `/api/admin/**` (rôle OWNER exigé par `SecurityConfig`).
- Chaque requête filtre sur `universe.owner_id` à partir de `@AuthenticationPrincipal OwnerPrincipal`.
  Avant le premier contrôleur admin : un point d'accès unique (ex. `UniverseAccess.requireOwned`),
  des dépôts sans `findById` nu sur les données d'univers, et un test à deux propriétaires.
- Ressource d'un autre propriétaire : répondre 404, jamais 403. Le 403 est réservé au CSRF
  (`apiWrite` renvoie automatiquement une écriture refusée en 403).
- Un 401 (session expirée) doit être traité à un seul endroit côté front, en gardant les brouillons locaux.
- L'identifiant du propriétaire n'est pas modifiable (index `principal_name` des sessions). Un futur
  changement de mot de passe doit supprimer les autres sessions et les lignes `known_device`.
- Côté front, toute écriture passe par `apiWrite` (`front/app/utils/api.ts`), qui ajoute le jeton CSRF.
- Les pages `/admin/**` sont gardées par `front/app/middleware/admin.global.ts` (confort d'affichage).

## Rappels

- Interface et textes en français ; libellés dans `front/i18n/locales/fr.json`.
- Aucun secret ni contenu d'univers dans le dépôt (public).
- Masquer dans l'interface n'est pas autoriser : l'API vérifie chaque accès.
