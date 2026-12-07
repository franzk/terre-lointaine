# Terre Lointaine

Portail encyclopédique de worldbuilding pour l'univers de Terre Lointaine : fiches, arbres généalogiques,
chronologies et carte, avec une administration réservée au propriétaire.

> **Projet réalisé entièrement par un agent IA.** Ce dépôt est une expérimentation d'un processus de
> développement « full IA » : le propriétaire rédige les spécifications, tranche les choix quand l'agent
> les lui soumet et fait la recette. Le code, les choix d'architecture détaillés, les tests, les revues,
> la CI et le déploiement sont produits par un agent IA (Claude, d'Anthropic). Ce code ne reflète donc
> pas les pratiques personnelles du propriétaire du dépôt.
>
> Architecture et décisions : [docs/DAT.md](docs/DAT.md) et [docs/adr](docs/adr/README.md), avec pour
> chaque décision qui l'a tranchée (le propriétaire ou l'agent).

## Structure

| Dossier | Contenu |
| --- | --- |
| `api/` | API Spring Boot 4, Java 25, Gradle (Kotlin DSL), PostgreSQL, Flyway |
| `front/` | Nuxt 4 en SSR : site public et administration, SCSS, i18n |
| `deploy/` | Compose de production, Nginx des médias, scripts de déploiement et de sauvegarde |
| `dev/` | PostgreSQL pour le développement local |

## Développement local

Prérequis : Java 25, Node 26, Docker.

```bash
docker compose -f dev/docker-compose.yml up -d   # PostgreSQL sur 127.0.0.1:5432

cd api && ./gradlew bootRun                       # API sur http://localhost:8080

cd front && npm install && npm run dev           # site sur http://localhost:3000
```

Le front relaie `/api/**` vers l'API (`NUXT_API_BASE`, par défaut `http://localhost:8080`).
En développement, le verrouillage du site est désactivé.

Compte propriétaire en local : lancer l'API avec `TL_SETUP_TOKEN=<24 caractères ou plus>` et
`TL_COOKIE_SECURE=false` (cookies sur http), puis ouvrir http://localhost:3000/admin.

## Tests

```bash
cd api && ./gradlew test          # Testcontainers : Docker requis
cd front && npm run lint && npm run typecheck && npm test
```

## Déploiement

Automatique à chaque fusion sur `main` (workflow GitHub **Build & Deploy**, relançable à la main). Mise en place du serveur : [deploy/SETUP.md](deploy/SETUP.md).

## Principes

- Une fiche est la source de vérité. Les routes publiques ne lisent que l'instantané publié, jamais l'état de travail.
- Isolation par univers et par propriétaire sur toutes les opérations, vérifiée côté serveur.
- Aucun service d'IA n'est nécessaire pour faire fonctionner l'application.
