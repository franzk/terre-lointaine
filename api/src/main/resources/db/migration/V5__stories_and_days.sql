-- Récits et référentiel temporel en jours (contrat 1.1, ADR 0018).

-- 1. Dates absolues en jours entiers, année fixe de 365 jours. Les dates absolues existantes (naissance,
--    décès, début et fin d'un événement de la frise principale) étaient en années : elles deviennent le
--    premier jour de leur année, avec la précision « year » (affichées comme avant, sans jour).
--    Les sous-frises gardent leurs décalages dans l'unité de leur parent. Même conversion pour l'état de
--    travail et l'instantané public : une fiche publiée reste publiée (données identiques).
CREATE FUNCTION pg_temp.year_to_days(d JSONB) RETURNS JSONB LANGUAGE sql IMMUTABLE AS $$
    SELECT CASE WHEN jsonb_typeof(d) = 'object' AND jsonb_typeof(d -> 'value') = 'number'
        THEN d || jsonb_build_object('value', (d ->> 'value')::bigint * 365, 'precision', 'year')
        ELSE d END
$$;

CREATE FUNCTION pg_temp.convert_dates(type_id TEXT, data JSONB) RETURNS JSONB LANGUAGE sql IMMUTABLE AS $$
    SELECT CASE
        WHEN type_id = 'character' THEN data
            || CASE WHEN data -> 'birth' IS NOT NULL THEN jsonb_build_object('birth', pg_temp.year_to_days(data -> 'birth')) ELSE '{}' END
            || CASE WHEN data -> 'death' IS NOT NULL THEN jsonb_build_object('death', pg_temp.year_to_days(data -> 'death')) ELSE '{}' END
        WHEN type_id = 'event' AND data ->> 'parentId' IS NULL THEN data
            || CASE WHEN data -> 'start' IS NOT NULL THEN jsonb_build_object('start', pg_temp.year_to_days(data -> 'start')) ELSE '{}' END
            || CASE WHEN data -> 'end' IS NOT NULL THEN jsonb_build_object('end', pg_temp.year_to_days(data -> 'end')) ELSE '{}' END
        ELSE data END
        -- 2. Présence dans la chronologie générale (oui par défaut : rien ne disparaît) et récits (aucun).
        || CASE WHEN type_id = 'event' THEN '{"inMainTimeline": true, "storyIds": []}'::jsonb ELSE '{}' END
$$;

-- Garde-fou : au-delà de ±2^53 jours, une date ne serait plus exacte côté navigateur (années > 2,4·10^13).
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM (SELECT type_id, data FROM entry UNION ALL SELECT type_id, data FROM public_entry) e,
               LATERAL (VALUES (data -> 'birth'), (data -> 'death'), (data -> 'start'), (data -> 'end')) AS d (date)
               WHERE e.type_id IN ('character', 'event') AND jsonb_typeof(d.date -> 'value') = 'number'
                 AND abs((d.date ->> 'value')::numeric) * 365 > 9007199254740991) THEN
        RAISE EXCEPTION 'V5 : date trop grande pour être convertie en jours';
    END IF;
END;
$$;

UPDATE entry SET data = pg_temp.convert_dates(type_id, data) WHERE type_id IN ('character', 'event');
UPDATE public_entry SET data = pg_temp.convert_dates(type_id, data) WHERE type_id IN ('character', 'event');

-- 3. Récit d'un univers : sa propre frise (événements racines dont storyIds le contient).
--    entry_id : fiche facultative qui porte le texte du récit (n'importe quel type).
CREATE TABLE story (
    universe_id TEXT    NOT NULL REFERENCES universe (id) ON DELETE CASCADE,
    id          TEXT    NOT NULL CHECK (id ~ '^[a-z0-9][a-z0-9_-]{0,127}$'),
    title       TEXT    NOT NULL CHECK (length(trim(title)) > 0 AND length(title) <= 300),
    summary     TEXT    CHECK (length(summary) <= 2000),
    entry_id    TEXT,
    position    INTEGER NOT NULL CHECK (position >= 0),
    PRIMARY KEY (universe_id, id),
    FOREIGN KEY (universe_id, entry_id) REFERENCES entry (universe_id, id) DEFERRABLE INITIALLY DEFERRED
);

CREATE TRIGGER story_revision_ins AFTER INSERT ON story REFERENCING NEW TABLE AS changed_rows
    FOR EACH STATEMENT EXECUTE FUNCTION bump_universe_revision();
CREATE TRIGGER story_revision_upd AFTER UPDATE ON story REFERENCING NEW TABLE AS changed_rows
    FOR EACH STATEMENT EXECUTE FUNCTION bump_universe_revision();
CREATE TRIGGER story_revision_del AFTER DELETE ON story REFERENCING OLD TABLE AS changed_rows
    FOR EACH STATEMENT EXECUTE FUNCTION bump_universe_revision();

-- Récits publics : copiés à chaque publication s'ils sont utilisés par un événement publié, purgés sinon
-- (même règle que public_track). entry_id n'est renvoyé que si cette fiche est publiée.
CREATE TABLE public_story (
    universe_id TEXT    NOT NULL REFERENCES universe (id) ON DELETE CASCADE,
    id          TEXT    NOT NULL,
    title       TEXT    NOT NULL,
    summary     TEXT,
    entry_id    TEXT,
    position    INTEGER NOT NULL,
    PRIMARY KEY (universe_id, id)
);

-- Frises des récits : événements publiés racines par récit.
CREATE INDEX public_entry_event_stories_idx ON public_entry USING gin ((data -> 'storyIds'))
    WHERE type_id = 'event';
