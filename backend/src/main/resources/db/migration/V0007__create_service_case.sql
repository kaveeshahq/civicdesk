-- IT cases: a problem someone reported, followed from the report to its close. Institution-
-- owned, following the pattern set out in V0003.

CREATE TABLE service_case (
    id                    uuid          NOT NULL DEFAULT uuidv7(),
    institution_id        uuid          NOT NULL,
    -- What people quote in letters and on the phone, such as IT-2026-0042. Numbered per
    -- institution, starting again each year.
    case_number           varchar(20)   NOT NULL,
    case_type             varchar(30)   NOT NULL,
    category              varchar(30)   NOT NULL,
    priority              varchar(10)   NOT NULL,
    status                varchar(30)   NOT NULL,
    title                 varchar(200)  NOT NULL,
    description           varchar(4000) NOT NULL,
    -- The equipment concerned, in words, until the asset register exists to link to.
    equipment_description varchar(300),
    equipment_identifier  varchar(100),           -- serial or inventory number
    reported_by           uuid          NOT NULL, -- a membership of this institution
    assigned_to           uuid,                   -- a membership of this institution
    department_id         uuid,
    location_id           uuid,
    next_action           varchar(300),
    resolution            varchar(2000),
    closed_at             timestamptz,
    version               bigint        NOT NULL DEFAULT 0,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    created_by            uuid          NOT NULL,
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    updated_by            uuid          NOT NULL,
    CONSTRAINT pk_service_case PRIMARY KEY (id),
    CONSTRAINT fk_service_case_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    -- Each of these pairs the id with the institution, so a case can only ever point at
    -- members, departments and locations of its own institution.
    CONSTRAINT fk_service_case_reported_by FOREIGN KEY (institution_id, reported_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_service_case_assigned_to FOREIGN KEY (institution_id, assigned_to)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_service_case_department FOREIGN KEY (institution_id, department_id)
        REFERENCES department (institution_id, id),
    CONSTRAINT fk_service_case_location FOREIGN KEY (institution_id, location_id)
        REFERENCES location (institution_id, id),
    CONSTRAINT fk_service_case_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_service_case_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_service_case_institution_id UNIQUE (institution_id, id),
    CONSTRAINT uq_service_case_number UNIQUE (institution_id, case_number),
    CONSTRAINT ck_service_case_type CHECK (case_type IN ('SERVICE_REQUEST', 'EQUIPMENT_REPAIR')),
    CONSTRAINT ck_service_case_category
        CHECK (category IN ('COMPUTER', 'PRINTER', 'NETWORK', 'SOFTWARE', 'EMAIL_ACCOUNT', 'OTHER')),
    CONSTRAINT ck_service_case_priority CHECK (priority IN ('LOW', 'NORMAL', 'HIGH', 'URGENT')),
    CONSTRAINT ck_service_case_status CHECK (status IN (
        'REPORTED', 'IN_PROGRESS', 'WAITING', 'RESOLVED',
        'LETTER_PREPARED', 'AWAITING_TRANSFER', 'DISPATCHED', 'RECEIVED', 'UNDER_INSPECTION',
        'AWAITING_APPROVAL', 'REPAIRING', 'RETURNED',
        'CLOSED', 'CANCELLED')),
    CONSTRAINT ck_service_case_title CHECK (title = btrim(title) AND title <> ''),
    CONSTRAINT ck_service_case_description CHECK (btrim(description) <> ''),
    -- A case is closed with an account of what was done, and only a closed case has a closing time.
    CONSTRAINT ck_service_case_resolution CHECK (status <> 'CLOSED' OR btrim(coalesce(resolution, '')) <> ''),
    CONSTRAINT ck_service_case_closed_at CHECK ((status = 'CLOSED') = (closed_at IS NOT NULL))
);

CREATE INDEX ix_service_case_status ON service_case (institution_id, status);
CREATE INDEX ix_service_case_reported_by ON service_case (institution_id, reported_by);
CREATE INDEX ix_service_case_assigned_to ON service_case (institution_id, assigned_to)
    WHERE assigned_to IS NOT NULL;
CREATE INDEX ix_service_case_department ON service_case (institution_id, department_id)
    WHERE department_id IS NOT NULL;

ALTER TABLE service_case ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON service_case TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON service_case TO ${appRole};

-- The last case number handed out, per institution and year. A new case takes the next one
-- inside its own transaction, so numbers are never repeated and never skipped.
CREATE TABLE service_case_number (
    institution_id uuid    NOT NULL,
    year           integer NOT NULL,
    last_number    integer NOT NULL,
    CONSTRAINT pk_service_case_number PRIMARY KEY (institution_id, year),
    CONSTRAINT fk_service_case_number_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT ck_service_case_number CHECK (last_number > 0)
);

ALTER TABLE service_case_number ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON service_case_number TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON service_case_number TO ${appRole};

-- Everything that happens to a case, in order: it was reported, edited, assigned, moved to
-- another stage, commented on. This is the case's history and its timeline. Rows are only
-- ever added, never changed or removed.
CREATE TABLE service_case_activity (
    id             uuid        NOT NULL DEFAULT uuidv7(),
    institution_id uuid        NOT NULL,
    case_id        uuid        NOT NULL,
    activity_type  varchar(30) NOT NULL,
    actor          uuid        NOT NULL,   -- the membership of whoever did it
    occurred_at    timestamptz NOT NULL DEFAULT now(),
    from_status    varchar(30),
    to_status      varchar(30),
    from_assignee  uuid,
    to_assignee    uuid,
    note           varchar(4000),
    CONSTRAINT pk_service_case_activity PRIMARY KEY (id),
    CONSTRAINT fk_case_activity_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_case_activity_case FOREIGN KEY (institution_id, case_id)
        REFERENCES service_case (institution_id, id),
    CONSTRAINT fk_case_activity_actor FOREIGN KEY (institution_id, actor)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_case_activity_from_assignee FOREIGN KEY (institution_id, from_assignee)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_case_activity_to_assignee FOREIGN KEY (institution_id, to_assignee)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT uq_service_case_activity_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_case_activity_type CHECK (activity_type IN (
        'REPORTED', 'DETAILS_CHANGED', 'STATUS_CHANGED', 'ASSIGNED', 'NEXT_ACTION_CHANGED', 'COMMENT'))
);

CREATE INDEX ix_case_activity_case ON service_case_activity (institution_id, case_id, occurred_at);

ALTER TABLE service_case_activity ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON service_case_activity TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

-- Read and add only: the history of a case cannot be rewritten.
GRANT SELECT, INSERT ON service_case_activity TO ${appRole};
