# Décisions d'architecture (ADR)

Une décision par fichier, jamais réécrite : une décision remplacée passe au statut
« remplacé par ADR NNNN » et la nouvelle décision prend un nouveau numéro.
« Tranché par » indique qui a fait le choix : Franz (propriétaire) ou l'agent.

| ADR | Décision | Tranché par |
| --- | --- | --- |
| [0001](0001-monorepo-public.md) | Monorepo public, sans secret ni contenu d'univers | Franz |
| [0002](0002-api-spring-boot.md) | API Spring Boot (Java 25, JPA, Flyway, Gradle Kotlin DSL) | Franz |
| [0003](0003-postgresql.md) | PostgreSQL 19 | Franz |
| [0004](0004-nuxt-ssr.md) | Un seul front Nuxt SSR pour le public et l'administration | Franz |
| [0005](0005-scss-sans-lib-ui.md) | SCSS sans bibliothèque de composants | Franz |
| [0006](0006-editeur-tiptap.md) | Éditeur de texte riche Tiptap | Franz |
| [0007](0007-cartes-et-graphes-svg.md) | Arbres et cartes en SVG avec d3-zoom et ELK | Franz |
| [0008](0008-authentification.md) | Authentification par session et mot de passe seul | Franz (principe), agent (détails) |
| [0009](0009-brouillon-et-publication.md) | État de travail privé et instantané public | Agent (d'après la spécification) |
| [0010](0010-medias-sur-disque.md) | Médias sur le disque du VPS | Franz (disque), agent (Nginx) |
| [0011](0011-hebergement-vps.md) | VPS IONOS partagé derrière ka-proxy, domaine tlne.fr | Franz |
| [0012](0012-sauvegardes.md) | Sauvegardes sur le VPS et export | Franz |
| [0013](0013-site-verrouille.md) | Site verrouillé par un mot de passe global jusqu'au lancement | Franz |
| [0014](0014-import-json.md) | Import JSON de masse | Franz |
| [0015](0015-pas-de-mcp-vocal.md) | Pas de serveur MCP : allers-retours JSON | Franz |
| [0016](0016-processus-full-ia.md) | Processus de développement « full IA » | Franz |
| [0017](0017-frise-chronologique.md) | Frise chronologique : sens adaptatif, vides compressés, pistes publiées avec leurs événements | Franz |
| [0018](0018-recits-et-jours.md) | Récits (chronologie par récit) et dates absolues en jours | Franz |

Modèle : copier un ADR existant, prendre le numéro suivant, remplir Contexte, Décision, Conséquences.
