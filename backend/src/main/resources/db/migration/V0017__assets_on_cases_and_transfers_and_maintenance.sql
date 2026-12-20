-- Cases and transfers can name the asset they are about, an asset follows the transfers that
-- carry it, and the work done on an asset is written down.

-- A case can name the asset it is about. What the case says about the equipment is then a
-- copy of the register's entry as it stood at that moment, so a case that names an asset
-- always describes it too.
ALTER TABLE service_case
    ADD COLUMN asset_id uuid,
    ADD CONSTRAINT fk_service_case_asset FOREIGN KEY (institution_id, asset_id) REFERENCES asset (institution_id, id),
    ADD CONSTRAINT ck_service_case_asset_described CHECK (asset_id IS NULL OR equipment_description IS NOT NULL);

CREATE INDEX ix_service_case_asset ON service_case (institution_id, asset_id) WHERE asset_id IS NOT NULL;

-- A transfer can name the asset that is being moved.
ALTER TABLE equipment_transfer
    ADD COLUMN asset_id uuid,
    ADD CONSTRAINT fk_equipment_transfer_asset FOREIGN KEY (institution_id, asset_id)
        REFERENCES asset (institution_id, id);

CREATE INDEX ix_equipment_transfer_asset ON equipment_transfer (institution_id, asset_id) WHERE asset_id IS NOT NULL;

-- Where an asset is when it is not at the location it is kept at: on its way somewhere, or at
-- a place outside the institution such as a repair shop. The place is in words, and the
-- reference names the record that says so (a transfer number). The asset register holds no
-- reference to transfers. An asset that has left for good, or an entry made by mistake, is
-- not away.
ALTER TABLE asset
    ADD COLUMN away_state     varchar(20),
    ADD COLUMN away_place     varchar(200),
    ADD COLUMN away_reference varchar(50),
    ADD CONSTRAINT ck_asset_away CHECK (
        (away_state IS NULL AND away_place IS NULL AND away_reference IS NULL)
        -- "IS NOT NULL" is said out loud: without it a missing state makes the whole check
        -- unknown, and a check that is unknown lets the row through.
        OR (away_state IS NOT NULL AND away_state IN ('IN_TRANSIT', 'OUTSIDE')
            AND away_place IS NOT NULL AND away_place = btrim(away_place) AND away_place <> ''
            AND away_reference IS NOT NULL AND away_reference = btrim(away_reference) AND away_reference <> ''
            AND status NOT IN ('DISPOSED', 'WITHDRAWN')));

-- Work done on an asset: a repair, a service, an upgrade or an inspection. A record is not
-- edited: one entered by mistake is withdrawn with a reason and stays on record.
CREATE TABLE asset_maintenance (
    id               uuid          NOT NULL DEFAULT uuidv7(),
    institution_id   uuid          NOT NULL,
    asset_id         uuid          NOT NULL,
    performed_on     date          NOT NULL,
    kind             varchar(20)   NOT NULL,
    description      varchar(2000) NOT NULL,  -- what was done
    performed_by     varchar(200)  NOT NULL,  -- who did it, in words: a person, a unit, a company
    cost             numeric(14, 2),          -- rupees
    case_id          uuid,                    -- the case the work was done under, if any
    recorded_by      uuid          NOT NULL,  -- the membership of whoever wrote it down
    withdrawn_reason varchar(500),
    withdrawn_by     uuid,                    -- the membership of whoever withdrew it
    version          bigint        NOT NULL DEFAULT 0,
    created_at       timestamptz   NOT NULL DEFAULT now(),
    created_by       uuid          NOT NULL,
    updated_at       timestamptz   NOT NULL DEFAULT now(),
    updated_by       uuid          NOT NULL,
    CONSTRAINT pk_asset_maintenance PRIMARY KEY (id),
    CONSTRAINT fk_asset_maintenance_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_asset_maintenance_asset FOREIGN KEY (institution_id, asset_id) REFERENCES asset (institution_id, id),
    CONSTRAINT fk_asset_maintenance_case FOREIGN KEY (institution_id, case_id)
        REFERENCES service_case (institution_id, id),
    CONSTRAINT fk_asset_maintenance_recorded_by FOREIGN KEY (institution_id, recorded_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_asset_maintenance_withdrawn_by FOREIGN KEY (institution_id, withdrawn_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_asset_maintenance_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_asset_maintenance_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_asset_maintenance_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_asset_maintenance_kind CHECK (kind IN ('REPAIR', 'SERVICE', 'UPGRADE', 'INSPECTION')),
    CONSTRAINT ck_asset_maintenance_description CHECK (description = btrim(description) AND description <> ''),
    CONSTRAINT ck_asset_maintenance_performed_by
        CHECK (performed_by = btrim(performed_by) AND performed_by <> ''),
    CONSTRAINT ck_asset_maintenance_cost CHECK (cost IS NULL OR cost >= 0),
    -- Exactly the withdrawn records say why and by whom.
    CONSTRAINT ck_asset_maintenance_withdrawn CHECK (
        (withdrawn_reason IS NULL) = (withdrawn_by IS NULL)
        AND (withdrawn_reason IS NULL OR btrim(withdrawn_reason) <> ''))
);

CREATE INDEX ix_asset_maintenance_asset ON asset_maintenance (institution_id, asset_id, performed_on);
CREATE INDEX ix_asset_maintenance_case ON asset_maintenance (institution_id, case_id) WHERE case_id IS NOT NULL;

ALTER TABLE asset_maintenance ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON asset_maintenance TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

-- Records are added and withdrawn, never removed.
GRANT SELECT, INSERT, UPDATE ON asset_maintenance TO ${appRole};

-- An asset's history also says when it left with a transfer and arrived, and what work was
-- written down for it.
ALTER TABLE asset_activity
    DROP CONSTRAINT ck_asset_activity_type,
    ADD CONSTRAINT ck_asset_activity_type CHECK (activity_type IN (
        'REGISTERED', 'DETAILS_CHANGED', 'WITHDRAWN', 'ASSIGNED', 'UNASSIGNED', 'MOVED', 'STATUS_CHANGED',
        'CONDITION_CHANGED', 'DISPOSED', 'DISPATCHED', 'RECEIVED', 'TRANSFER_WITHDRAWN',
        'MAINTENANCE_RECORDED', 'MAINTENANCE_WITHDRAWN'));
