-- Compte du propriétaire : mot de passe haché (BCrypt via DelegatingPasswordEncoder, préfixe {bcrypt}).
-- Aucune ligne n'existe encore en production : le premier compte est créé par la page d'installation.
ALTER TABLE owner ADD COLUMN password_hash TEXT NOT NULL;

-- Sessions Spring Session JDBC (schéma fourni par spring-session-jdbc, schema-postgresql.sql).
-- En base plutôt qu'en mémoire : un déploiement ne déconnecte pas le propriétaire.
CREATE TABLE spring_session (
    primary_id            CHAR(36)     NOT NULL,
    session_id            CHAR(36)     NOT NULL,
    creation_time         BIGINT       NOT NULL,
    last_access_time      BIGINT       NOT NULL,
    max_inactive_interval INT          NOT NULL,
    expiry_time           BIGINT       NOT NULL,
    principal_name        VARCHAR(100),
    CONSTRAINT spring_session_pk PRIMARY KEY (primary_id)
);

CREATE UNIQUE INDEX spring_session_ix1 ON spring_session (session_id);
CREATE INDEX spring_session_ix2 ON spring_session (expiry_time);
CREATE INDEX spring_session_ix3 ON spring_session (principal_name);

CREATE TABLE spring_session_attributes (
    session_primary_id CHAR(36)     NOT NULL,
    attribute_name     VARCHAR(200) NOT NULL,
    attribute_bytes    BYTEA        NOT NULL,
    CONSTRAINT spring_session_attributes_pk PRIMARY KEY (session_primary_id, attribute_name),
    CONSTRAINT spring_session_attributes_fk FOREIGN KEY (session_primary_id)
        REFERENCES spring_session (primary_id) ON DELETE CASCADE
);

-- Appareils sur lesquels le propriétaire s'est déjà connecté (cookie TL_DEVICE, seule l'empreinte
-- SHA-256 est stockée). Un appareil connu n'est pas soumis au plafond global d'essais de connexion :
-- une attaque distribuée ne peut pas empêcher le propriétaire de se reconnecter depuis son téléphone.
CREATE TABLE known_device (
    token_hash  BYTEA       PRIMARY KEY,
    owner_id    UUID        NOT NULL REFERENCES owner (id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_used_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX known_device_owner_idx ON known_device (owner_id);
