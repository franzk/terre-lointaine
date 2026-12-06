---
name: pr
description: "À appliquer avant chaque commit poussé et chaque fusion de PR dans ce dépôt : trois revues (bugs, sécurité, architecture) et mise à jour de la documentation d'architecture."
---

# Préparer et fusionner une PR

Le propriétaire ne relit pas le code : ces étapes sont le seul contrôle avant la production
(déploiement automatique à chaque fusion sur `main`).

## 1. Trois revues distinctes

Chacune par un relecteur indépendant (sous-agent neuf, sans le contexte de l'auteur) :

1. **Bugs** : logique, cas limites, erreurs, concurrence, tests manquants.
2. **Sécurité** : authentification, autorisation, CSRF, XSS, injections, secrets, en-têtes,
   isolation par univers, fuite de brouillons dans les routes publiques.
3. **Architecture** : découpage, cohérence avec l'existant, dette, simplicité, conventions du dépôt
   (voir `CLAUDE.md`), et cohérence avec `docs/`.

Le relecteur part du diff de la PR (`git diff origin/main...HEAD`). Il ne lit le code voisin que
lorsque c'est nécessaire pour comprendre une modification, jamais tout le dépôt. Il rend une liste
courte : gravité (bloquant / important / mineur), fichier:ligne, problème, correction proposée.

Corriger, puis redonner le diff corrigé à un nouveau relecteur du même thème. Pour économiser les tokens :

- un seul tour si le sujet est simple ;
- deux tours pour la sécurité ;
- arrêt dès qu'il ne reste que des points mineurs.

## 2. Documentation d'architecture

Si la PR change un choix technique (dépendance structurante, schéma, sécurité, déploiement, processus) :

- ajouter un ADR dans `docs/adr/` (numéro suivant), en indiquant qui a tranché : Franz ou l'agent ;
  une décision remplacée n'est pas réécrite, elle passe au statut « remplacé par ADR NNNN » ;
- mettre à jour la table de `docs/adr/README.md` et les sections concernées de `docs/DAT.md`.

## 3. Fusion

- CI verte obligatoire ; fusion par l'agent.
- Résumer dans la description de la PR ce que chaque revue a trouvé et corrigé, les points mineurs
  laissés de côté, et les ADR ajoutés.
- Prévenir Franz une fois déployé, pour qu'il fasse la recette.
