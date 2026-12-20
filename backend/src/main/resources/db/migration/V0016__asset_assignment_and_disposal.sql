-- What happens to an asset after it is in the register: who holds it, where it is moved to,
-- what it is used for and what state it is in, and how it leaves the institution for good.

ALTER TABLE asset
    -- How the asset left the institution, once it has.
    ADD COLUMN disposed_on        date,
    ADD COLUMN disposal_method    varchar(30),
    ADD COLUMN disposal_reason    varchar(500),
    -- The paper that allowed it, such as a board of survey report.
    ADD COLUMN disposal_reference varchar(100),
    DROP CONSTRAINT ck_asset_status,
    ADD CONSTRAINT ck_asset_status
        CHECK (status IN ('IN_USE', 'IN_STORE', 'UNDER_REPAIR', 'DISPOSED', 'WITHDRAWN')),
    ADD CONSTRAINT ck_asset_disposal_method CHECK (disposal_method IS NULL OR disposal_method IN (
        'CONDEMNED', 'SOLD', 'DONATED', 'TRANSFERRED_OUT', 'LOST', 'OTHER')),
    -- Exactly the disposed assets say when, how and why; the reference is optional.
    ADD CONSTRAINT ck_asset_disposal CHECK (
        (status = 'DISPOSED') = (disposed_on IS NOT NULL)
        AND (disposed_on IS NULL) = (disposal_method IS NULL)
        AND (disposed_on IS NULL) = (disposal_reason IS NULL)
        AND (disposal_reason IS NULL OR btrim(disposal_reason) <> '')
        AND (disposal_reference IS NULL
             OR (disposed_on IS NOT NULL AND disposal_reference = btrim(disposal_reference)
                 AND disposal_reference <> ''))),
    -- An asset is not disposed of before it was bought.
    ADD CONSTRAINT ck_asset_disposed_after_purchase
        CHECK (disposed_on IS NULL OR purchased_on IS NULL OR disposed_on >= purchased_on);

-- Who holds an asset, period by period: a person, a department, or both. The row without an
-- end is who holds it now; the others are who held it before. Rows are never deleted.
CREATE TABLE asset_assignment (
    id                   uuid         NOT NULL DEFAULT uuidv7(),
    institution_id       uuid         NOT NULL,
    asset_id             uuid         NOT NULL,
    -- The person: a member of the institution, or a name in words for someone who has no
    -- account. Never both.
    holder_membership_id uuid,
    holder_name          varchar(200),
    department_id        uuid,
    assigned_on          date         NOT NULL,
    assigned_by          uuid         NOT NULL,  -- the membership of whoever recorded it
    note                 varchar(500),
    ended_on             date,
    ended_by             uuid,                   -- the membership of whoever recorded the end
    version              bigint       NOT NULL DEFAULT 0,
    created_at           timestamptz  NOT NULL DEFAULT now(),
    created_by           uuid         NOT NULL,
    updated_at           timestamptz  NOT NULL DEFAULT now(),
    updated_by           uuid         NOT NULL,
    CONSTRAINT pk_asset_assignment PRIMARY KEY (id),
    CONSTRAINT fk_asset_assignment_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    -- Each of these pairs the id with the institution, so an asset can only ever be held by a
    -- member and a department of its own institution.
    CONSTRAINT fk_asset_assignment_asset FOREIGN KEY (institution_id, asset_id) REFERENCES asset (institution_id, id),
    CONSTRAINT fk_asset_assignment_holder FOREIGN KEY (institution_id, holder_membership_id)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_asset_assignment_department FOREIGN KEY (institution_id, department_id)
        REFERENCES department (institution_id, id),
    CONSTRAINT fk_asset_assignment_assigned_by FOREIGN KEY (institution_id, assigned_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_asset_assignment_ended_by FOREIGN KEY (institution_id, ended_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_asset_assignment_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_asset_assignment_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_asset_assignment_institution_id UNIQUE (institution_id, id),
    -- Held by somebody: a person, a department, or both. The person is named one way only.
    CONSTRAINT ck_asset_assignment_holder CHECK (
        (holder_membership_id IS NOT NULL OR holder_name IS NOT NULL OR department_id IS NOT NULL)
        AND NOT (holder_membership_id IS NOT NULL AND holder_name IS NOT NULL)
        AND (holder_name IS NULL OR (holder_name = btrim(holder_name) AND holder_name <> ''))),
    CONSTRAINT ck_asset_assignment_note CHECK (note IS NULL OR btrim(note) <> ''),
    -- When it ended and who recorded that go together, and it does not end before it began.
    CONSTRAINT ck_asset_assignment_end CHECK (
        (ended_on IS NULL) = (ended_by IS NULL) AND (ended_on IS NULL OR ended_on >= assigned_on))
);

-- An asset is held by one person or department at a time.
CREATE UNIQUE INDEX uq_asset_assignment_current ON asset_assignment (institution_id, asset_id)
    WHERE ended_on IS NULL;
CREATE INDEX ix_asset_assignment_asset ON asset_assignment (institution_id, asset_id, assigned_on);
CREATE INDEX ix_asset_assignment_holder ON asset_assignment (institution_id, holder_membership_id)
    WHERE ended_on IS NULL;
CREATE INDEX ix_asset_assignment_department ON asset_assignment (institution_id, department_id)
    WHERE ended_on IS NULL;

ALTER TABLE asset_assignment ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON asset_assignment TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON asset_assignment TO ${appRole};

-- An asset's history also says when it was given to someone, taken back, moved, put to
-- another use, found in another condition, and disposed of.
ALTER TABLE asset_activity
    DROP CONSTRAINT ck_asset_activity_type,
    ADD CONSTRAINT ck_asset_activity_type CHECK (activity_type IN (
        'REGISTERED', 'DETAILS_CHANGED', 'WITHDRAWN', 'ASSIGNED', 'UNASSIGNED', 'MOVED', 'STATUS_CHANGED',
        'CONDITION_CHANGED', 'DISPOSED'));
