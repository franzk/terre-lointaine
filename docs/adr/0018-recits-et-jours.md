# ADR 0018 : Récits et référentiel temporel en jours

- Statut : accepté
- Date : 2026-12-09
- Tranché par : Franz (jours entiers, année de 365 jours, récit = objet dédié + fiche facultative), l'agent (mise en œuvre)

## Contexte

Tous les événements d'un univers étaient dans une seule chronologie : l'histoire générale, les parcours
des personnages et les scènes détaillées des récits s'y mêlaient. Les dates racines étaient en années,
trop grossières pour dater une scène. Le contrat JSON est utilisé par des lots existants (ChatGPT).

## Décision

- **Récit** : objet dédié de l'univers (`story` : titre, résumé, ordre, fiche facultative `entry_id` qui
  porte son texte riche et sa page). Les fiches restent communes à tous les récits.
- **Rattachement** : dans `data` de l'événement racine : `storyIds` (plusieurs récits) et `inMainTimeline`
  (chronologie générale), indépendants. Les sous-événements suivent leur parent (chronologies imbriquées
  inchangées). Stocké dans `data` : la publication de l'événement publie ses rattachements, et l'état
  « modifié » les couvre sans code de plus.
- **Publication** : un récit devient public avec le premier événement publié qui le cite (copie dans
  `public_story`, comme `public_track`) et en sort quand plus aucun ne le cite. Ensuite, ses retouches
  restent privées (état « modifié » dans l'administration), même si l'on republie un de ses événements,
  jusqu'à « Publier » sur le récit ou « Tout publier ». La suppression est immédiate et totale : l'identifiant est retiré des événements de travail
  et publiés (qui restent publiés), si bien qu'un récit recréé sous le même identifiant repart de zéro.
  Publication, import et administration des récits verrouillent l'univers (pas de croisement).
- **Temps** : référentiel absolu commun en jours entiers, année fixe de 365 jours. Les dates existantes
  (années) deviennent le premier jour de leur année avec `precision: "year"` (migration V5, état de travail
  et instantané public identiques : rien ne repasse en « modifié »).
- **Contrat 1.1** : `stories`, `storyIds`, `inMainTimeline`, `precision`. Le 1.0 reste accepté : ses dates
  absolues sont converties (×365) à la lecture ; `storyIds`/`inMainTimeline` absents = valeurs actuelles
  gardées. L'export produit du 1.1.
- **Identifiant** : tiré du titre à la création (`la-nuit-du-serment`), jamais changé ensuite, car les
  lots JSON et les adresses publiques (`/chronologie?recit=`) le citent. Il peut donc garder la trace d'un
  titre de travail : l'administration le dit.
- **API** : `GET /api/public/universes/{u}/timeline?story=` et `/stories` ; administration
  `/api/admin/universes/{u}/stories` (création, `PUT` qui remplace titre, résumé et fiche, suppression,
  `POST …/publish`) et `PUT …/events/{e}/timelines`. L'ordre des récits se règle par import.

## Conséquences

- La chronologie générale ne s'allège que lorsque Franz retire les scènes (`inMainTimeline: false`),
  depuis l'administration ou par import : rien n'est masqué automatiquement.
- Une date en jours dépasse vite les petites valeurs : les bornes restent celles des entiers exacts
  en JavaScript (±2⁵³) ; la migration V5 s'arrête si une date existante les dépasserait.
- Contrôle « l'enfant dépasse la fin du parent » : bloquant si le lot modifie l'un des deux, simple
  avertissement pour un écart déjà enregistré (le passage aux jours rend comparables des sous-frises qui
  ne l'étaient pas).
- `precision: "year"` n'existe que pour les dates absolues et tombe sur un début d'année ; une fin à
  l'année près couvre toute l'année (contrôle des sous-frises en jours ou en années).
- Plafonds : 200 récits par univers, 100 récits par événement. Saisie refusée = 422 `{message}`
  (`AdminErrorHandler`, commun à l'administration).
- Les récits initiaux d'un univers se créent dans l'administration (aucun contenu d'univers dans le dépôt).
