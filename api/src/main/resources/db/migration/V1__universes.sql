-- Socle de l'isolation : chaque donnée appartiendra à un univers, lui-même rattaché à un propriétaire.
-- Les tables de fiches, relations, médias et l'instantané public arrivent dans les PR suivantes.

CREATE TABLE owner (
    id          UUID PRIMARY KEY,
    username    TEXT        NOT NULL UNIQUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE universe (
    id          TEXT        PRIMARY KEY CHECK (id ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    owner_id    UUID        NOT NULL REFERENCES owner (id),
    title       TEXT        NOT NULL CHECK (length(trim(title)) > 0),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX universe_owner_idx ON universe (owner_id);
