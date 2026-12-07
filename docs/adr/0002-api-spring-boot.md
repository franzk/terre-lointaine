# ADR 0002 : API Spring Boot (Java 25, JPA, Flyway, Gradle Kotlin DSL)

- Statut : accepté
- Date : 2026-12-04
- Tranché par : Franz

## Contexte

Il faut une API robuste et connue du propriétaire.

## Décision

Spring Boot 4 sur Java 25 (threads virtuels), Spring Data JPA (`ddl-auto: validate`), schéma géré uniquement par Flyway, build Gradle en Kotlin DSL.

## Conséquences

Toute évolution du schéma passe par une migration `V<n>__*.sql`. Les tests d'intégration utilisent Testcontainers (Docker requis).
