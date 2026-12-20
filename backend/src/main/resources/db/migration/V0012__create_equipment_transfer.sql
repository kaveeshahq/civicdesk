-- Equipment transfers: one piece of equipment moving from one place to another, such as a
-- broken computer sent from a centre to Head Office for inspection. Institution-owned,
-- following the pattern in V0003.

CREATE TABLE equipment_transfer (
    id               uuid          NOT NULL DEFAULT uuidv7(),
    institution_id   uuid          NOT NULL,
    -- What people quote, such as TR-2026-0015. Per institution, starting again each year.
    transfer_number  varchar(20)   NOT NULL,
    status           varchar(20)   NOT NULL,
    -- The equipment is described in words until the asset register exists.
    item_description varchar(300)  NOT NULL,
    item_identifier  varchar(100),           -- its serial or inventory number
    accessories      varchar(500),           -- what travels with it: cables, a mouse, its box
    reason           varchar(1000) NOT NULL, -- why it is being moved
    -- Each end of the journey is either one of the institution's own locations or an outside
    -- place written in words, such as a repair shop.
    from_location_id uuid,
    from_place       varchar(200),
    to_location_id   uuid,
    to_place         varchar(200),
    requested_by     uuid          NOT NULL, -- a membership of this institution
    version          bigint        NOT NULL DEFAULT 0,
    created_at       timestamptz   NOT NULL DEFAULT now(),
    created_by       uuid          NOT NULL,
    updated_at       timestamptz   NOT NULL DEFAULT now(),
    updated_by       uuid          NOT NULL,
    CONSTRAINT pk_equipment_transfer PRIMARY KEY (id),
    CONSTRAINT fk_equipment_transfer_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    -- Each of these pairs the id with the institution, so a transfer can only ever run
    -- between locations, and be requested by a member, of its own institution.
    CONSTRAINT fk_equipment_transfer_from_location FOREIGN KEY (institution_id, from_location_id)
        REFERENCES location (institution_id, id),
    CONSTRAINT fk_equipment_transfer_to_location FOREIGN KEY (institution_id, to_location_id)
        REFERENCES location (institution_id, id),
    CONSTRAINT fk_equipment_transfer_requested_by FOREIGN KEY (institution_id, requested_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_equipment_transfer_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_equipment_transfer_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_equipment_transfer_institution_id UNIQUE (institution_id, id),
    CONSTRAINT uq_equipment_transfer_number UNIQUE (institution_id, transfer_number),
    CONSTRAINT ck_equipment_transfer_status CHECK (status IN ('REQUESTED')),
    CONSTRAINT ck_equipment_transfer_item
        CHECK (item_description = btrim(item_description) AND item_description <> ''),
    CONSTRAINT ck_equipment_transfer_identifier
        CHECK (item_identifier IS NULL OR (item_identifier = btrim(item_identifier) AND item_identifier <> '')),
    CONSTRAINT ck_equipment_transfer_accessories CHECK (accessories IS NULL OR btrim(accessories) <> ''),
    CONSTRAINT ck_equipment_transfer_reason CHECK (btrim(reason) <> ''),
    -- Each end is named exactly one way.
    CONSTRAINT ck_equipment_transfer_from CHECK (
        (from_location_id IS NULL) <> (from_place IS NULL)
        AND (from_place IS NULL OR (from_place = btrim(from_place) AND from_place <> ''))),
    CONSTRAINT ck_equipment_transfer_to CHECK (
        (to_location_id IS NULL) <> (to_place IS NULL)
        AND (to_place IS NULL OR (to_place = btrim(to_place) AND to_place <> ''))),
    -- At least one end is the institution's own, and the two ends are different places.
    CONSTRAINT ck_equipment_transfer_own_end CHECK (from_location_id IS NOT NULL OR to_location_id IS NOT NULL),
    CONSTRAINT ck_equipment_transfer_route CHECK (from_location_id IS DISTINCT FROM to_location_id)
);

CREATE INDEX ix_equipment_transfer_status ON equipment_transfer (institution_id, status);
CREATE INDEX ix_equipment_transfer_from ON equipment_transfer (institution_id, from_location_id);
CREATE INDEX ix_equipment_transfer_to ON equipment_transfer (institution_id, to_location_id);

ALTER TABLE equipment_transfer ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON equipment_transfer TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON equipment_transfer TO ${appRole};

-- The last transfer number handed out, per institution and year. A new transfer takes the next
-- one inside its own transaction, so numbers are never repeated and never skipped.
CREATE TABLE equipment_transfer_number (
    institution_id uuid    NOT NULL,
    year           integer NOT NULL,
    last_number    integer NOT NULL,
    CONSTRAINT pk_equipment_transfer_number PRIMARY KEY (institution_id, year),
    CONSTRAINT fk_equipment_transfer_number_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT ck_equipment_transfer_number CHECK (last_number > 0)
);

ALTER TABLE equipment_transfer_number ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON equipment_transfer_number TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON equipment_transfer_number TO ${appRole};

-- Everything that happens to a transfer, in order. Rows are only ever added, never changed
-- or removed.
CREATE TABLE equipment_transfer_activity (
    id             uuid        NOT NULL DEFAULT uuidv7(),
    institution_id uuid        NOT NULL,
    transfer_id    uuid        NOT NULL,
    activity_type  varchar(30) NOT NULL,
    actor          uuid        NOT NULL,   -- the membership of whoever did it
    occurred_at    timestamptz NOT NULL DEFAULT now(),
    note           varchar(4000),          -- what changed, or the reason given
    CONSTRAINT pk_equipment_transfer_activity PRIMARY KEY (id),
    CONSTRAINT fk_equipment_transfer_activity_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_equipment_transfer_activity_transfer FOREIGN KEY (institution_id, transfer_id)
        REFERENCES equipment_transfer (institution_id, id),
    CONSTRAINT fk_equipment_transfer_activity_actor FOREIGN KEY (institution_id, actor)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT uq_equipment_transfer_activity_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_equipment_transfer_activity_type CHECK (activity_type IN ('REQUESTED', 'DETAILS_CHANGED'))
);

CREATE INDEX ix_equipment_transfer_activity_transfer
    ON equipment_transfer_activity (institution_id, transfer_id, occurred_at);

ALTER TABLE equipment_transfer_activity ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON equipment_transfer_activity TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

-- Read and add only: the history of a transfer cannot be rewritten.
GRANT SELECT, INSERT ON equipment_transfer_activity TO ${appRole};
