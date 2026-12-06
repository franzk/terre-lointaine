# Consignes pour Claude

Le propriétaire (Franz) ne relit pas le code lui-même : Claude ouvre une PR par sujet, la relit,
la fusionne quand la CI est verte, puis le déploiement part automatiquement de `main`.

## Revues obligatoires avant chaque commit poussé et chaque fusion

Faire trois revues distinctes, chacune par un relecteur indépendant (sous-agent neuf, sans le
contexte de l'auteur) :

1. **Bugs** : logique, cas limites, erreurs, concurrence, tests manquants.
2. **Sécurité** : authentification, autorisation, CSRF, XSS, injections, secrets, en-têtes,
   isolation par univers, fuite de brouillons dans les routes publiques.
3. **Architecture** : découpage, cohérence avec l'existant, dette, simplicité, conventions du dépôt.

Pour chaque thème, faire plusieurs allers-retours entre l'auteur et un relecteur : corriger ce qui
est trouvé, puis redonner le code corrigé à un nouveau relecteur, jusqu'à ce qu'il ne trouve plus
rien d'important. Résumer dans la PR ce que chaque revue a trouvé et corrigé.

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
