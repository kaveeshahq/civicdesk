-- Incidents: something that disrupts IT for many people at once, such as the network being
-- down at a centre. One person's broken computer stays a case. Institution-owned, following
-- the pattern in V0003.

CREATE TABLE incident (
    id               uuid          NOT NULL DEFAULT uuidv7(),
    institution_id   uuid          NOT NULL,
    -- What people quote, such as INC-2026-0003. Per institution, starting again each year.
    incident_number  varchar(20)   NOT NULL,
    status           varchar(20)   NOT NULL,
    category         varchar(20)   NOT NULL,
    severity         varchar(20)   NOT NULL,
    -- A major incident is one that those in charge must be told about, whatever its severity.
    major            boolean       NOT NULL DEFAULT false,
    title            varchar(200)  NOT NULL,
    description      varchar(4000) NOT NULL,
    started_at       timestamptz   NOT NULL,  -- when the disruption began
    restored_at      timestamptz,             -- when things worked again, even by a workaround
    asset_id         uuid,                    -- the asset at fault, if one is known
    assigned_to      uuid          NOT NULL,  -- the membership of whoever is responsible for it
    recorded_by      uuid          NOT NULL,  -- the membership of whoever wrote it down
    resolution       varchar(4000),           -- what put it right
    withdrawn_reason varchar(500),            -- why it was entered by mistake
    version          bigint        NOT NULL DEFAULT 0,
    created_at       timestamptz   NOT NULL DEFAULT now(),
    created_by       uuid          NOT NULL,
    updated_at       timestamptz   NOT NULL DEFAULT now(),
    updated_by       uuid          NOT NULL,
    CONSTRAINT pk_incident PRIMARY KEY (id),
    CONSTRAINT fk_incident_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    -- Each of these pairs the id with the institution, so an incident can only name an asset
    -- and members of its own institution.
    CONSTRAINT fk_incident_asset FOREIGN KEY (institution_id, asset_id) REFERENCES asset (institution_id, id),
    CONSTRAINT fk_incident_assigned_to FOREIGN KEY (institution_id, assigned_to)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_incident_recorded_by FOREIGN KEY (institution_id, recorded_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_incident_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_incident_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_incident_institution_id UNIQUE (institution_id, id),
    CONSTRAINT uq_incident_number UNIQUE (institution_id, incident_number),
    CONSTRAINT ck_incident_status
        CHECK (status IN ('OPEN', 'INVESTIGATING', 'MITIGATED', 'RESOLVED', 'CLOSED', 'WITHDRAWN')),
    CONSTRAINT ck_incident_category CHECK (category IN (
        'NETWORK', 'INTERNET', 'EMAIL', 'SERVER', 'SOFTWARE', 'SECURITY', 'POWER', 'OTHER')),
    CONSTRAINT ck_incident_severity CHECK (severity IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    CONSTRAINT ck_incident_title CHECK (title = btrim(title) AND title <> ''),
    CONSTRAINT ck_incident_description CHECK (btrim(description) <> ''),
    -- Things cannot work again before they stopped working.
    CONSTRAINT ck_incident_restored CHECK (restored_at IS NULL OR restored_at >= started_at),
    -- Once an incident is resolved or closed it says when things worked again and what put it
    -- right. One that is still being looked into has no resolution yet.
    CONSTRAINT ck_incident_resolved CHECK (
        (status NOT IN ('RESOLVED', 'CLOSED') OR (restored_at IS NOT NULL AND resolution IS NOT NULL))
        AND (status NOT IN ('OPEN', 'INVESTIGATING') OR (restored_at IS NULL AND resolution IS NULL))
        AND (status <> 'MITIGATED' OR (restored_at IS NOT NULL AND resolution IS NULL))
        AND (resolution IS NULL OR btrim(resolution) <> '')),
    -- Exactly the withdrawn incidents give a reason.
    CONSTRAINT ck_incident_withdrawn_reason CHECK (
        (status = 'WITHDRAWN') = (withdrawn_reason IS NOT NULL)
        AND (withdrawn_reason IS NULL OR btrim(withdrawn_reason) <> ''))
);

CREATE INDEX ix_incident_status ON incident (institution_id, status);
CREATE INDEX ix_incident_started ON incident (institution_id, started_at);
CREATE INDEX ix_incident_asset ON incident (institution_id, asset_id) WHERE asset_id IS NOT NULL;
CREATE INDEX ix_incident_assigned_to ON incident (institution_id, assigned_to);

ALTER TABLE incident ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON incident TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON incident TO ${appRole};

-- The last incident number handed out, per institution and year. A new incident takes the
-- next one inside its own transaction, so numbers are never repeated and never skipped.
CREATE TABLE incident_number (
    institution_id uuid    NOT NULL,
    year           integer NOT NULL,
    last_number    integer NOT NULL,
    CONSTRAINT pk_incident_number PRIMARY KEY (institution_id, year),
    CONSTRAINT fk_incident_number_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT ck_incident_number CHECK (last_number > 0)
);

ALTER TABLE incident_number ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON incident_number TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON incident_number TO ${appRole};

-- The locations an incident affects. One that turns out not to be affected is taken off, not
-- deleted: the row stays, marked with who removed it and when.
CREATE TABLE incident_location (
    id             uuid        NOT NULL DEFAULT uuidv7(),
    institution_id uuid        NOT NULL,
    incident_id    uuid        NOT NULL,
    location_id    uuid        NOT NULL,
    added_by       uuid        NOT NULL,  -- a membership of this institution
    removed_by     uuid,
    removed_at     timestamptz,
    version        bigint      NOT NULL DEFAULT 0,
    created_at     timestamptz NOT NULL DEFAULT now(),
    created_by     uuid        NOT NULL,
    updated_at     timestamptz NOT NULL DEFAULT now(),
    updated_by     uuid        NOT NULL,
    CONSTRAINT pk_incident_location PRIMARY KEY (id),
    CONSTRAINT fk_incident_location_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_incident_location_incident FOREIGN KEY (institution_id, incident_id)
        REFERENCES incident (institution_id, id),
    CONSTRAINT fk_incident_location_location FOREIGN KEY (institution_id, location_id)
        REFERENCES location (institution_id, id),
    CONSTRAINT fk_incident_location_added_by FOREIGN KEY (institution_id, added_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_incident_location_removed_by FOREIGN KEY (institution_id, removed_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_incident_location_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_incident_location_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_incident_location_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_incident_location_removed CHECK ((removed_at IS NULL) = (removed_by IS NULL))
);

-- A location is on an incident at most once at a time.
CREATE UNIQUE INDEX uq_incident_location_current ON incident_location (institution_id, incident_id, location_id)
    WHERE removed_at IS NULL;
CREATE INDEX ix_incident_location_location ON incident_location (institution_id, location_id)
    WHERE removed_at IS NULL;

ALTER TABLE incident_location ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON incident_location TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON incident_location TO ${appRole};

-- The cases that are part of an incident: the reports of the people it affected. The case is
-- referred to by its id only; it belongs to another module. A link made by mistake is taken
-- off, not deleted.
CREATE TABLE incident_case (
    id             uuid        NOT NULL DEFAULT uuidv7(),
    institution_id uuid        NOT NULL,
    incident_id    uuid        NOT NULL,
    case_id        uuid        NOT NULL,
    linked_by      uuid        NOT NULL,  -- a membership of this institution
    removed_by     uuid,
    removed_at     timestamptz,
    version        bigint      NOT NULL DEFAULT 0,
    created_at     timestamptz NOT NULL DEFAULT now(),
    created_by     uuid        NOT NULL,
    updated_at     timestamptz NOT NULL DEFAULT now(),
    updated_by     uuid        NOT NULL,
    CONSTRAINT pk_incident_case PRIMARY KEY (id),
    CONSTRAINT fk_incident_case_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_incident_case_incident FOREIGN KEY (institution_id, incident_id)
        REFERENCES incident (institution_id, id),
    CONSTRAINT fk_incident_case_case FOREIGN KEY (institution_id, case_id)
        REFERENCES service_case (institution_id, id),
    CONSTRAINT fk_incident_case_linked_by FOREIGN KEY (institution_id, linked_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_incident_case_removed_by FOREIGN KEY (institution_id, removed_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_incident_case_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_incident_case_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_incident_case_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_incident_case_removed CHECK ((removed_at IS NULL) = (removed_by IS NULL))
);

-- A case is part of at most one incident at a time. It may join another after it was taken
-- off the first.
CREATE UNIQUE INDEX uq_incident_case_current ON incident_case (institution_id, case_id) WHERE removed_at IS NULL;
CREATE INDEX ix_incident_case_incident ON incident_case (institution_id, incident_id) WHERE removed_at IS NULL;

ALTER TABLE incident_case ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON incident_case TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON incident_case TO ${appRole};

-- Everything that happens to an incident, in order: its timeline. Rows are only ever added,
-- never changed or removed.
CREATE TABLE incident_activity (
    id             uuid        NOT NULL DEFAULT uuidv7(),
    institution_id uuid        NOT NULL,
    incident_id    uuid        NOT NULL,
    activity_type  varchar(30) NOT NULL,
    actor          uuid        NOT NULL,   -- the membership of whoever did it
    occurred_at    timestamptz NOT NULL DEFAULT now(),
    from_status    varchar(20),
    to_status      varchar(20),
    note           varchar(4000),          -- what changed, what was said, or the reason given
    CONSTRAINT pk_incident_activity PRIMARY KEY (id),
    CONSTRAINT fk_incident_activity_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_incident_activity_incident FOREIGN KEY (institution_id, incident_id)
        REFERENCES incident (institution_id, id),
    CONSTRAINT fk_incident_activity_actor FOREIGN KEY (institution_id, actor)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT uq_incident_activity_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_incident_activity_type CHECK (activity_type IN (
        'RECORDED', 'DETAILS_CHANGED', 'STATUS_CHANGED', 'ASSIGNED', 'UPDATE', 'CASE_LINKED', 'CASE_UNLINKED',
        'WITHDRAWN'))
);

CREATE INDEX ix_incident_activity_incident ON incident_activity (institution_id, incident_id, occurred_at);

ALTER TABLE incident_activity ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON incident_activity TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

-- Read and add only: the timeline of an incident cannot be rewritten.
GRANT SELECT, INSERT ON incident_activity TO ${appRole};

-- A case's timeline also says what happened to the incident it is part of. The entry
-- describes the incident in words; it holds no reference to it, so cases do not depend on
-- incidents.
ALTER TABLE service_case_activity
    DROP CONSTRAINT ck_case_activity_type,
    ADD CONSTRAINT ck_case_activity_type CHECK (activity_type IN (
        'REPORTED', 'DETAILS_CHANGED', 'STATUS_CHANGED', 'ASSIGNED', 'NEXT_ACTION_CHANGED', 'COMMENT',
        'LETTER_LINKED', 'LETTER_UNLINKED', 'LETTER_SENT', 'LETTER_WITHDRAWN',
        'TRANSFER_LINKED', 'TRANSFER_UNLINKED', 'TRANSFER_DISPATCHED', 'TRANSFER_RECEIVED',
        'TRANSFER_CORRECTED', 'TRANSFER_CANCELLED', 'TRANSFER_WITHDRAWN',
        'INCIDENT_LINKED', 'INCIDENT_UNLINKED', 'INCIDENT_MITIGATED', 'INCIDENT_RESOLVED', 'INCIDENT_REOPENED',
        'INCIDENT_WITHDRAWN'));
