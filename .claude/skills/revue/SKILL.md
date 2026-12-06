---
name: revue
description: Revues obligatoires (bugs, sécurité, architecture) avant chaque commit poussé et chaque fusion de PR dans ce dépôt.
---

# Revue d'une PR

Le propriétaire ne relit pas le code : ces revues sont le seul contrôle avant la fusion.

## Trois revues distinctes

Chacune par un relecteur indépendant (sous-agent neuf, sans le contexte de l'auteur) :

1. **Bugs** : logique, cas limites, erreurs, concurrence, tests manquants.
2. **Sécurité** : authentification, autorisation, CSRF, XSS, injections, secrets, en-têtes,
   isolation par univers, fuite de brouillons dans les routes publiques.
3. **Architecture** : découpage, cohérence avec l'existant, dette, simplicité, conventions du dépôt
   (voir `CLAUDE.md`).

## Périmètre

Le relecteur part du diff de la PR (`git diff origin/main...HEAD`). Il ne lit le code voisin que
lorsque c'est nécessaire pour comprendre une modification, jamais tout le dépôt. Il rend une liste
courte : gravité (bloquant / important / mineur), fichier:ligne, problème, correction proposée.

## Allers-retours

Corriger ce qui est trouvé, puis redonner le diff corrigé à un nouveau relecteur du même thème.
Pour économiser les tokens :

- un seul tour si le sujet est simple ;
- deux tours pour la sécurité ;
- arrêt dès qu'il ne reste que des points mineurs.

## Compte rendu

Résumer dans la description de la PR ce que chaque revue a trouvé et corrigé, et les points mineurs
laissés de côté.
