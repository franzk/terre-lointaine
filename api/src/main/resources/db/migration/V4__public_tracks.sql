-- Pistes publiques : copiées depuis track à la publication d'un événement qui les utilise.
-- Une piste n'est lue publiquement que si au moins un événement publié de sa frise y est rattaché.
CREATE TABLE public_track (
    universe_id     TEXT    NOT NULL REFERENCES universe (id) ON DELETE CASCADE,
    id              TEXT    NOT NULL,
    title           TEXT    NOT NULL,
    parent_event_id TEXT,
    position        INTEGER NOT NULL,
    PRIMARY KEY (universe_id, id)
);

-- Événements publiés d'une frise (parentId dans data).
CREATE INDEX public_entry_event_parent_idx ON public_entry (universe_id, (data ->> 'parentId'))
    WHERE type_id = 'event';
