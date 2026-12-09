# Document d'architecture technique (DAT)

Vue d'ensemble de Terre Lointaine telle qu'elle est en production. Les raisons de chaque choix sont
dans les [ADR](adr/README.md). Ce document est mis à jour par toute PR qui change l'architecture.

## 1. Objet

Portail encyclopédique d'un univers de fiction : fiches, arbres généalogiques, chronologies et carte,
avec un site public et une administration réservée au propriétaire (un seul compte).

## 2. Vue d'ensemble

```
Navigateur ── HTTPS ──> ka-proxy (TLS Let's Encrypt, VPS partagé)
                          ├── tlne.fr ─────> tl-front (Nuxt SSR) ── /api/** ──> tl-api (Spring Boot) ──> tl-db (PostgreSQL)
                          └── médias ──────> tl-media (Nginx, lecture seule)            │
                                                                                         └── disque : TL_MEDIA_PATH
```

| Composant | Technologie | Rôle |
| --- | --- | --- |
| `tl-front` | Nuxt 4 SSR, SCSS, i18n, nuxt-security | Site public, administration `/admin`, verrou global, relais `/api/**` |
| `tl-api` | Spring Boot 4, Java 25, JPA, Flyway, Spring Security, Spring Session JDBC | Règles métier, authentification, import/export, publication |
| `tl-db` | PostgreSQL 19 | Données de travail, instantané public, sessions |
| `tl-media` | Nginx stable | Médias publics en lecture seule |

## 3. Application

### API (`api/`, paquet `fr.tlne.api`)

- `auth` : installation du compte (`TL_SETUP_TOKEN`), connexion par mot de passe (BCrypt), limitation
  des tentatives, appareils connus.
- `config` : `SecurityConfig` (`/api/admin/**` exige le rôle OWNER, CSRF), `SessionConfig` (cookie `TL_SESSION`).
- `universe` : `UniverseAccess`, point d'accès unique qui vérifie que l'univers appartient au propriétaire.
- `editorial` : état de travail, `publication` (copie vers l'instantané public), `publicsite` (lecture
  publique), `exchange` (import JSON validé par JSON Schema, export JSON), `markdown` (rendu assaini),
  `story` (administration des récits et des chronologies des événements, ADR 0018). Bornes et temps du
  contrat : `ContractLimits`, `ContractTime`.
- `common` : réponses partagées, dont `AdminErrorHandler` (saisie refusée = 422 `{ "message": … }`).

### Front (`front/`)

- Pages publiques en SSR (référencement), pages `/admin/**` gardées par un middleware (confort uniquement).
- Toute écriture passe par `apiWrite` (`front/app/utils/api.ts`), qui ajoute le jeton CSRF.
- Libellés en français dans `front/i18n/locales/fr.json`.

## 4. Données

- Schéma géré par Flyway uniquement (`api/src/main/resources/db/migration`), validé par Hibernate au démarrage.
- Toutes les tables éditoriales sont clées par univers et filtrées par propriétaire.
- Deux jeux de tables : état de travail (privé) et `public_*` (instantané publié, seul lu par `/api/public/**`).
- Champs propres à chaque type de fiche en JSONB, selon le contrat JSON (`docs/contrat/`, schéma `import.schema.json`).
- Révision d'univers : chaque écriture de l'état de travail l'avance, ce qui périme les aperçus d'import.
- Chronologie : pistes publiques dans `public_track`, copiées à la publication d'un événement qui les utilise (ADR 0017).
- Récits : table `story` ; rattachement dans `data` des événements racines (`storyIds`, `inMainTimeline`) ; `public_story` publiée avec ses événements puis sur action explicite. Dates absolues en jours entiers, année de 365 jours (ADR 0018).
- Contrat JSON : version 1.1 (1.0 acceptée et convertie), documenté dans `docs/contrat/`.

## 5. Sécurité

- Le serveur vérifie chaque accès ; une ressource d'un autre propriétaire répond 404.
- Session en cookie HttpOnly et Secure, CSRF sur toutes les écritures, en-têtes de sécurité par nuxt-security.
- Texte riche rendu depuis Markdown puis assaini (OWASP HTML Sanitizer).
- Conteneurs sans capacités, en lecture seule, `no-new-privileges`, limites mémoire/CPU/processus.
- Secrets uniquement dans les secrets GitHub et le `.env` du serveur ; dépôt public sans secret.

## 6. Exploitation

- **CI** (`.github/workflows/ci.yml`) : tests API (Testcontainers), lint, typage, tests et build du front.
- **Déploiement** (`.github/workflows/deploy.yml`) : à chaque fusion sur `main` (hors Markdown), images
  construites et publiées sur GHCR, puis `deploy/scripts/deploy.sh` sur le VPS par SSH.
- **Réseau** : `tl-internal` interne ; seuls `tl-front` et `tl-media` rejoignent le réseau de ka-proxy.
  Aucun port publié sur l'hôte.
- **Sauvegardes** : `deploy/scripts/backup.sh` (dump PostgreSQL et médias, conservés 14 jours sur le VPS).
- **Supervision** : `deploy/scripts/status.sh`, endpoint `/actuator/health`.
- **Mise en place du serveur** : [deploy/SETUP.md](../deploy/SETUP.md).

## 7. Évolutions prévues

Livré : chronologie publique (ADR 0017), récits et chronologie par récit (ADR 0018). Prévu : éditeur Tiptap pour la saisie manuelle, médias, arbres et cartes en SVG (d3-zoom, ELK), sauvegarde
complète en ZIP, ouverture du site au public.
