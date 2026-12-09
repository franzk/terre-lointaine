# ADR 0017 : Frise chronologique

- Statut : accepté (complété par ADR 0018 : récits, dates racines en jours)
- Date : 2026-12-07
- Tranché par : Franz (sens, échelle, publication des pistes), l'agent (mise en œuvre)

## Contexte

La spec (§ 7) demande une frise principale en années signées, des sous-frises imbriquées à l'unité
locale (année, jour, heure, minute), des pistes parallèles et une navigation tactile. Les dates d'un
univers sont très inégalement réparties (quelques dates très anciennes, beaucoup de récentes).

## Décision

- Sens : temps vers le bas sur mobile (pistes en colonnes), vers la droite sur grand écran (≥ 48rem).
- Échelle : proportionnelle par morceaux entre dates consécutives ; un vide trop long est ramené à
  un plafond et marqué « ≈ ». L'ordre et les durées courtes restent fidèles.
- Zoom : d3-zoom (ADR 0007) n'étire que l'axe du temps ; le texte garde sa taille.
- Sous-frise : URL propre `/chronologie/{événement}` ; vue liste et sélection dans l'URL (`?vue=liste`,
  `?e=`), position de zoom gardée en `sessionStorage` : le retour arrière retrouve le contexte.
- Publication : une piste est copiée dans `public_track` quand on publie un événement qui l'utilise ;
  elle n'est montrée que si un événement publié de sa frise y est rattaché. Un événement n'apparaît
  que dans la frise de son parent publié, et seulement si ses décalages sont dans l'unité publiée du
  parent (`public_entry.axis_unit`) : après un changement d'unité, parent et enfants se republient
  ensemble (« Tout publier »), sans conversion ni publication en cascade.
- API : `GET /api/public/universes/{u}/timeline[/{événement}]`, projection filtrée (dates, piste, extrait),
  jamais `data` brut.

## Conséquences

- Pas de saisie des pistes dans l'administration pour l'instant : elles viennent de l'import JSON.
- La frise est rendue côté client (SVG) ; la vue liste reste disponible pour l'accessibilité.
