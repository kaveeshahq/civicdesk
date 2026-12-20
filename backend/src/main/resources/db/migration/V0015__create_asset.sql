-- The asset register: the institution's IT equipment, one row per piece. Until now a piece of
-- equipment was only words typed on a case or a transfer. Institution-owned, following the
-- pattern in V0003.

CREATE TABLE asset (
    id                 uuid          NOT NULL DEFAULT uuidv7(),
    institution_id     uuid          NOT NULL,
    -- What CivicDesk calls it, such as AST-0042. Per institution, in order, never reused. It
    -- does not start again each year: a piece of equipment is kept for many years.
    asset_number       varchar(20)   NOT NULL,
    status             varchar(20)   NOT NULL,
    category           varchar(30)   NOT NULL,
    description        varchar(300)  NOT NULL, -- make and model, in words
    -- The number in the institution's own inventory book, such as BOR/INV/2021/0456. Not
    -- every piece has one yet.
    inventory_number   varchar(100),
    serial_number      varchar(100),           -- the manufacturer's
    physical_condition varchar(20)   NOT NULL,
    location_id        uuid          NOT NULL, -- where it is kept
    purchased_on       date,
    supplier           varchar(200),
    purchase_cost      numeric(14, 2),         -- in rupees
    purchase_reference varchar(100),           -- an order, invoice or goods received note
    warranty_until     date,                   -- the last day of the warranty
    notes              varchar(2000),
    withdrawn_reason   varchar(500),           -- why the entry was made by mistake
    registered_by      uuid          NOT NULL, -- a membership of this institution
    version            bigint        NOT NULL DEFAULT 0,
    created_at         timestamptz   NOT NULL DEFAULT now(),
    created_by         uuid          NOT NULL,
    updated_at         timestamptz   NOT NULL DEFAULT now(),
    updated_by         uuid          NOT NULL,
    CONSTRAINT pk_asset PRIMARY KEY (id),
    CONSTRAINT fk_asset_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    -- Each of these pairs the id with the institution, so an asset can only ever be kept at a
    -- location, and be registered by a member, of its own institution.
    CONSTRAINT fk_asset_location FOREIGN KEY (institution_id, location_id)
        REFERENCES location (institution_id, id),
    CONSTRAINT fk_asset_registered_by FOREIGN KEY (institution_id, registered_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_asset_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_asset_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_asset_institution_id UNIQUE (institution_id, id),
    CONSTRAINT uq_asset_number UNIQUE (institution_id, asset_number),
    CONSTRAINT ck_asset_status CHECK (status IN ('IN_USE', 'IN_STORE', 'UNDER_REPAIR', 'WITHDRAWN')),
    CONSTRAINT ck_asset_category CHECK (category IN (
        'DESKTOP', 'LAPTOP', 'MONITOR', 'PRINTER', 'SCANNER', 'UPS', 'NETWORK_DEVICE', 'SERVER', 'PROJECTOR',
        'OTHER')),
    CONSTRAINT ck_asset_condition CHECK (physical_condition IN ('GOOD', 'FAIR', 'POOR', 'NOT_WORKING')),
    CONSTRAINT ck_asset_description CHECK (description = btrim(description) AND description <> ''),
    CONSTRAINT ck_asset_inventory_number
        CHECK (inventory_number IS NULL OR (inventory_number = btrim(inventory_number) AND inventory_number <> '')),
    CONSTRAINT ck_asset_serial_number
        CHECK (serial_number IS NULL OR (serial_number = btrim(serial_number) AND serial_number <> '')),
    CONSTRAINT ck_asset_supplier CHECK (supplier IS NULL OR (supplier = btrim(supplier) AND supplier <> '')),
    CONSTRAINT ck_asset_purchase_reference CHECK (
        purchase_reference IS NULL OR (purchase_reference = btrim(purchase_reference) AND purchase_reference <> '')),
    CONSTRAINT ck_asset_notes CHECK (notes IS NULL OR btrim(notes) <> ''),
    CONSTRAINT ck_asset_purchase_cost CHECK (purchase_cost IS NULL OR purchase_cost >= 0),
    -- A warranty does not end before the day the thing was bought.
    CONSTRAINT ck_asset_warranty
        CHECK (warranty_until IS NULL OR purchased_on IS NULL OR warranty_until >= purchased_on),
    -- Exactly the entries made by mistake say why.
    CONSTRAINT ck_asset_withdrawn_reason CHECK (
        (status = 'WITHDRAWN') = (withdrawn_reason IS NOT NULL)
        AND (withdrawn_reason IS NULL OR btrim(withdrawn_reason) <> ''))
);

-- An inventory number names one piece of equipment, however it is typed. An entry made by
-- mistake gives its number up, so the right entry can carry it.
CREATE UNIQUE INDEX uq_asset_inventory_number ON asset (institution_id, lower(inventory_number))
    WHERE inventory_number IS NOT NULL AND status <> 'WITHDRAWN';

CREATE INDEX ix_asset_status ON asset (institution_id, status);
CREATE INDEX ix_asset_category ON asset (institution_id, category);
CREATE INDEX ix_asset_location ON asset (institution_id, location_id);

ALTER TABLE asset ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON asset TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON asset TO ${appRole};

-- The last asset number handed out, per institution. A new asset takes the next one inside its
-- own transaction, so numbers are never repeated and never skipped.
CREATE TABLE asset_number (
    institution_id uuid    NOT NULL,
    last_number    integer NOT NULL,
    CONSTRAINT pk_asset_number PRIMARY KEY (institution_id),
    CONSTRAINT fk_asset_number_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT ck_asset_number CHECK (last_number > 0)
);

ALTER TABLE asset_number ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON asset_number TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON asset_number TO ${appRole};

-- Everything that happens to an asset's entry, in order. Rows are only ever added, never
-- changed or removed.
CREATE TABLE asset_activity (
    id             uuid        NOT NULL DEFAULT uuidv7(),
    institution_id uuid        NOT NULL,
    asset_id       uuid        NOT NULL,
    activity_type  varchar(30) NOT NULL,
    actor          uuid        NOT NULL,   -- the membership of whoever did it
    occurred_at    timestamptz NOT NULL DEFAULT now(),
    note           varchar(4000),          -- what changed, or the reason given
    CONSTRAINT pk_asset_activity PRIMARY KEY (id),
    CONSTRAINT fk_asset_activity_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_asset_activity_asset FOREIGN KEY (institution_id, asset_id) REFERENCES asset (institution_id, id),
    CONSTRAINT fk_asset_activity_actor FOREIGN KEY (institution_id, actor)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT uq_asset_activity_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_asset_activity_type CHECK (activity_type IN ('REGISTERED', 'DETAILS_CHANGED', 'WITHDRAWN'))
);

CREATE INDEX ix_asset_activity_asset ON asset_activity (institution_id, asset_id, occurred_at);

ALTER TABLE asset_activity ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON asset_activity TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

-- Read and add only: the history of an asset cannot be rewritten.
GRANT SELECT, INSERT ON asset_activity TO ${appRole};

-- A new built-in role: the Asset Manager, who keeps the register without being IT staff.
ALTER TABLE institution_membership_role
    DROP CONSTRAINT ck_membership_role_code,
    ADD CONSTRAINT ck_membership_role_code
        CHECK (role_code IN ('INSTITUTION_ADMIN', 'IT_OFFICER', 'ASSET_MANAGER', 'DEPARTMENT_MANAGER', 'STAFF'));
