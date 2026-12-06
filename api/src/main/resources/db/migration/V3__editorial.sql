-- Données éditoriales d'un univers : état de travail (modifiable, privé) et instantané public
-- (copié à la publication, seul lu par /api/public/**). Toutes les tables sont clées par univers.

-- Compteur de l'état de travail : l'aperçu d'un import note sa valeur, la confirmation est refusée
-- si l'état a changé entre-temps.
ALTER TABLE universe ADD COLUMN revision BIGINT NOT NULL DEFAULT 0;

CREATE TABLE entry_type (
    universe_id TEXT    NOT NULL REFERENCES universe (id) ON DELETE CASCADE,
    id          TEXT    NOT NULL CHECK (id ~ '^[a-z0-9][a-z0-9_-]{0,127}$'),
    label       TEXT    NOT NULL CHECK (length(trim(label)) > 0 AND length(label) <= 300),
    native      BOOLEAN NOT NULL DEFAULT false,
    PRIMARY KEY (universe_id, id)
);

-- Les cinq types natifs existent dès la création de l'univers et ne sont pas redéfinis par l'import.
CREATE FUNCTION seed_native_entry_types() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO entry_type (universe_id, id, label, native) VALUES
        (NEW.id, 'character', 'Personnages', true),
        (NEW.id, 'event', 'Événements', true),
        (NEW.id, 'place', 'Lieux', true),
        (NEW.id, 'people', 'Peuples et civilisations', true),
        (NEW.id, 'principle', 'Principes', true);
    RETURN NEW;
END;
$$;

CREATE TRIGGER universe_native_entry_types
    AFTER INSERT ON universe
    FOR EACH ROW EXECUTE FUNCTION seed_native_entry_types();

INSERT INTO entry_type (universe_id, id, label, native)
SELECT u.id, t.id, t.label, true
FROM universe u
CROSS JOIN (VALUES
    ('character', 'Personnages'),
    ('event', 'Événements'),
    ('place', 'Lieux'),
    ('people', 'Peuples et civilisations'),
    ('principle', 'Principes')) AS t (id, label);

-- Univers initial du propriétaire déjà installé (les installations suivantes le créent à l'installation).
INSERT INTO universe (id, owner_id, title)
SELECT 'terre-lointaine', id, 'Terre Lointaine' FROM owner
WHERE (SELECT count(*) FROM owner) = 1
ON CONFLICT DO NOTHING;

-- Fiche, version de travail. data suit le contrat JSON (objet strict selon le type).
-- Pas encore de colonne d'illustration : les médias arrivent dans un lot suivant.
CREATE TABLE entry (
    universe_id   TEXT        NOT NULL REFERENCES universe (id) ON DELETE CASCADE,
    id            TEXT        NOT NULL CHECK (id ~ '^[a-z0-9][a-z0-9_-]{0,127}$'),
    type_id       TEXT        NOT NULL,
    title         TEXT        NOT NULL CHECK (length(trim(title)) > 0 AND length(title) <= 300),
    body_markdown TEXT        NOT NULL,
    data          JSONB       NOT NULL CHECK (jsonb_typeof(data) = 'object'),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (universe_id, id),
    FOREIGN KEY (universe_id, type_id) REFERENCES entry_type (universe_id, id) DEFERRABLE INITIALLY DEFERRED
);

CREATE INDEX entry_type_idx ON entry (universe_id, type_id);

-- Les clés étrangères vers entry sont vérifiées en fin de transaction : la suppression d'un univers
-- (en cascade) ne dépend pas de l'ordre de suppression des tables.

-- Filiation : parent biologique → enfant. Pas de suppression en cascade silencieuse depuis une fiche.
CREATE TABLE parentage (
    universe_id TEXT NOT NULL REFERENCES universe (id) ON DELETE CASCADE,
    parent_id   TEXT NOT NULL,
    child_id    TEXT NOT NULL,
    PRIMARY KEY (universe_id, parent_id, child_id),
    CHECK (parent_id <> child_id),
    FOREIGN KEY (universe_id, parent_id) REFERENCES entry (universe_id, id) DEFERRABLE INITIALLY DEFERRED,
    FOREIGN KEY (universe_id, child_id) REFERENCES entry (universe_id, id) DEFERRABLE INITIALLY DEFERRED
);

CREATE INDEX parentage_child_idx ON parentage (universe_id, child_id);

-- Union symétrique : la paire est rangée (first_id < second_id), ce qui rend la clé non ordonnée.
CREATE TABLE partnership (
    universe_id TEXT NOT NULL REFERENCES universe (id) ON DELETE CASCADE,
    first_id    TEXT NOT NULL,
    second_id   TEXT NOT NULL,
    PRIMARY KEY (universe_id, first_id, second_id),
    CHECK (first_id < second_id),
    FOREIGN KEY (universe_id, first_id) REFERENCES entry (universe_id, id) DEFERRABLE INITIALLY DEFERRED,
    FOREIGN KEY (universe_id, second_id) REFERENCES entry (universe_id, id) DEFERRABLE INITIALLY DEFERRED
);

CREATE TABLE family_tree (
    universe_id TEXT NOT NULL REFERENCES universe (id) ON DELETE CASCADE,
    id          TEXT NOT NULL CHECK (id ~ '^[a-z0-9][a-z0-9_-]{0,127}$'),
    title       TEXT NOT NULL CHECK (length(trim(title)) > 0 AND length(title) <= 300),
    PRIMARY KEY (universe_id, id)
);

CREATE TABLE family_tree_member (
    universe_id  TEXT    NOT NULL,
    tree_id      TEXT    NOT NULL,
    character_id TEXT    NOT NULL,
    position     INTEGER NOT NULL,
    PRIMARY KEY (universe_id, tree_id, character_id),
    FOREIGN KEY (universe_id, tree_id) REFERENCES family_tree (universe_id, id) ON DELETE CASCADE,
    FOREIGN KEY (universe_id, character_id) REFERENCES entry (universe_id, id) DEFERRABLE INITIALLY DEFERRED
);

-- Piste narrative d'une frise : parent_event_id NULL = frise principale.
CREATE TABLE track (
    universe_id     TEXT    NOT NULL REFERENCES universe (id) ON DELETE CASCADE,
    id              TEXT    NOT NULL CHECK (id ~ '^[a-z0-9][a-z0-9_-]{0,127}$'),
    title           TEXT    NOT NULL CHECK (length(trim(title)) > 0 AND length(title) <= 300),
    parent_event_id TEXT,
    position        INTEGER NOT NULL CHECK (position >= 0),
    PRIMARY KEY (universe_id, id),
    FOREIGN KEY (universe_id, parent_event_id) REFERENCES entry (universe_id, id) DEFERRABLE INITIALLY DEFERRED
);

-- Toute écriture de l'état de travail avance la révision de l'univers (aperçu d'import périmé → 409),
-- quel que soit le code qui écrit (import aujourd'hui, saisie manuelle demain).
CREATE FUNCTION bump_universe_revision() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE universe SET revision = revision + 1
    WHERE id IN (SELECT DISTINCT universe_id FROM changed_rows);
    RETURN NULL;
END;
$$;

DO $$
DECLARE
    t TEXT;
BEGIN
    FOREACH t IN ARRAY ARRAY['entry_type', 'entry', 'parentage', 'partnership', 'family_tree',
                             'family_tree_member', 'track'] LOOP
        EXECUTE format('CREATE TRIGGER %1$s_revision_ins AFTER INSERT ON %1$s REFERENCING NEW TABLE AS changed_rows
                        FOR EACH STATEMENT EXECUTE FUNCTION bump_universe_revision()', t);
        EXECUTE format('CREATE TRIGGER %1$s_revision_upd AFTER UPDATE ON %1$s REFERENCING NEW TABLE AS changed_rows
                        FOR EACH STATEMENT EXECUTE FUNCTION bump_universe_revision()', t);
        EXECUTE format('CREATE TRIGGER %1$s_revision_del AFTER DELETE ON %1$s REFERENCING OLD TABLE AS changed_rows
                        FOR EACH STATEMENT EXECUTE FUNCTION bump_universe_revision()', t);
    END LOOP;
END;
$$;

-- Instantané public. Seules ces tables sont lues par /api/public/**.
-- Règle pour les lots suivants (arbres, chronologie, carte) : une relation ou un objet de configuration
-- n'est public que s'il a été copié dans une table public_* lors d'une publication explicite, et une
-- relation n'y figure que si ses deux extrémités sont publiées. public_entry.data n'est jamais renvoyé
-- tel quel (il contient parentId/trackId) : seulement via une projection filtrée.
CREATE TABLE public_entry (
    universe_id   TEXT        NOT NULL,
    id            TEXT        NOT NULL,
    type_id       TEXT        NOT NULL,
    title         TEXT        NOT NULL,
    body_markdown TEXT        NOT NULL,
    data          JSONB       NOT NULL,
    excerpt       TEXT        NOT NULL,
    published_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (universe_id, id),
    FOREIGN KEY (universe_id, id) REFERENCES entry (universe_id, id) ON DELETE CASCADE
);

CREATE INDEX public_entry_type_idx ON public_entry (universe_id, type_id);

-- Libellé public d'un type, copié à la publication d'une fiche de ce type.
CREATE TABLE public_type (
    universe_id TEXT NOT NULL REFERENCES universe (id) ON DELETE CASCADE,
    id          TEXT NOT NULL,
    label       TEXT NOT NULL,
    PRIMARY KEY (universe_id, id)
);

-- Mentions des fiches publiées (source publiée → cible publiée ou non), pour les références inverses.
CREATE TABLE public_mention (
    universe_id TEXT NOT NULL,
    source_id   TEXT NOT NULL,
    target_id   TEXT NOT NULL,
    PRIMARY KEY (universe_id, source_id, target_id),
    FOREIGN KEY (universe_id, source_id) REFERENCES public_entry (universe_id, id) ON DELETE CASCADE
);

CREATE INDEX public_mention_target_idx ON public_mention (universe_id, target_id);
