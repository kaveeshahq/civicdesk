-- Problems: the cause behind trouble that keeps coming back, such as a switch that fails every
-- few weeks or a printer that five cases have been reported about. An incident is put right
-- when things work again; a problem is put right when it will not happen again.
-- Institution-owned, following the pattern in V0003.

CREATE TABLE problem (
    id               uuid          NOT NULL DEFAULT uuidv7(),
    institution_id   uuid          NOT NULL,
    -- What people quote, such as PRB-2026-0003. Per institution, starting again each year.
    problem_number   varchar(20)   NOT NULL,
    status           varchar(20)   NOT NULL,
    category         varchar(20)   NOT NULL,
    title            varchar(200)  NOT NULL,
    description      varchar(4000) NOT NULL,
    root_cause       varchar(4000),           -- what is behind it, once that is known
    workaround       varchar(4000),           -- what to do meanwhile
    -- A known issue is one IT staff should recognise when a new case or incident comes in.
    known_issue      boolean       NOT NULL DEFAULT false,
    asset_id         uuid,                    -- the asset the trouble keeps happening to, if any
    assigned_to      uuid          NOT NULL,  -- the membership of whoever is responsible for it
    recorded_by      uuid          NOT NULL,  -- the membership of whoever wrote it down
    resolution       varchar(4000),           -- what was done so that it will not happen again
    withdrawn_reason varchar(500),            -- why it was entered by mistake
    version          bigint        NOT NULL DEFAULT 0,
    created_at       timestamptz   NOT NULL DEFAULT now(),
    created_by       uuid          NOT NULL,
    updated_at       timestamptz   NOT NULL DEFAULT now(),
    updated_by       uuid          NOT NULL,
    CONSTRAINT pk_problem PRIMARY KEY (id),
    CONSTRAINT fk_problem_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    -- Paired with institution_id, so a problem cannot name an asset or a member of another
    -- institution.
    CONSTRAINT fk_problem_asset FOREIGN KEY (institution_id, asset_id) REFERENCES asset (institution_id, id),
    CONSTRAINT fk_problem_assigned_to FOREIGN KEY (institution_id, assigned_to)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_problem_recorded_by FOREIGN KEY (institution_id, recorded_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_problem_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_problem_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_problem_institution_id UNIQUE (institution_id, id),
    CONSTRAINT uq_problem_number UNIQUE (institution_id, problem_number),
    CONSTRAINT ck_problem_status
        CHECK (status IN ('OPEN', 'INVESTIGATING', 'IDENTIFIED', 'RESOLVED', 'CLOSED', 'WITHDRAWN')),
    CONSTRAINT ck_problem_category CHECK (category IN (
        'HARDWARE', 'NETWORK', 'INTERNET', 'EMAIL', 'SERVER', 'SOFTWARE', 'SECURITY', 'POWER', 'OTHER')),
    CONSTRAINT ck_problem_title CHECK (title = btrim(title) AND title <> ''),
    CONSTRAINT ck_problem_description CHECK (btrim(description) <> ''),
    -- From the moment the cause is identified the problem says what it is. Before that it
    -- does not claim to know.
    CONSTRAINT ck_problem_root_cause CHECK (
        (status NOT IN ('IDENTIFIED', 'RESOLVED', 'CLOSED') OR root_cause IS NOT NULL)
        AND (status NOT IN ('OPEN', 'INVESTIGATING') OR root_cause IS NULL)
        AND (root_cause IS NULL OR btrim(root_cause) <> '')),
    -- Once a problem is resolved or closed it says what was done about the cause. Before that
    -- it has no resolution.
    CONSTRAINT ck_problem_resolved CHECK (
        (status NOT IN ('RESOLVED', 'CLOSED') OR resolution IS NOT NULL)
        AND (status NOT IN ('OPEN', 'INVESTIGATING', 'IDENTIFIED') OR resolution IS NULL)
        AND (resolution IS NULL OR btrim(resolution) <> '')),
    -- A known issue tells people what to do meanwhile.
    CONSTRAINT ck_problem_known_issue CHECK (
        (NOT known_issue OR workaround IS NOT NULL)
        AND (workaround IS NULL OR btrim(workaround) <> '')),
    -- Exactly the withdrawn problems give a reason.
    CONSTRAINT ck_problem_withdrawn_reason CHECK (
        (status = 'WITHDRAWN') = (withdrawn_reason IS NOT NULL)
        AND (withdrawn_reason IS NULL OR btrim(withdrawn_reason) <> ''))
);

CREATE INDEX ix_problem_status ON problem (institution_id, status);
CREATE INDEX ix_problem_asset ON problem (institution_id, asset_id) WHERE asset_id IS NOT NULL;
CREATE INDEX ix_problem_assigned_to ON problem (institution_id, assigned_to);
CREATE INDEX ix_problem_known_issue ON problem (institution_id) WHERE known_issue;

ALTER TABLE problem ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON problem TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON problem TO ${appRole};

-- The last problem number handed out, per institution and year.
CREATE TABLE problem_number (
    institution_id uuid    NOT NULL,
    year           integer NOT NULL,
    last_number    integer NOT NULL,
    CONSTRAINT pk_problem_number PRIMARY KEY (institution_id, year),
    CONSTRAINT fk_problem_number_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT ck_problem_number CHECK (last_number > 0)
);

ALTER TABLE problem_number ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON problem_number TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON problem_number TO ${appRole};

-- The incidents a problem is behind. The incident is referred to by its id only; it belongs
-- to another module. A link made by mistake is taken off, not deleted.
CREATE TABLE problem_incident (
    id             uuid        NOT NULL DEFAULT uuidv7(),
    institution_id uuid        NOT NULL,
    problem_id     uuid        NOT NULL,
    incident_id    uuid        NOT NULL,
    linked_by      uuid        NOT NULL,  -- a membership of this institution
    removed_by     uuid,
    removed_at     timestamptz,
    version        bigint      NOT NULL DEFAULT 0,
    created_at     timestamptz NOT NULL DEFAULT now(),
    created_by     uuid        NOT NULL,
    updated_at     timestamptz NOT NULL DEFAULT now(),
    updated_by     uuid        NOT NULL,
    CONSTRAINT pk_problem_incident PRIMARY KEY (id),
    CONSTRAINT fk_problem_incident_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_problem_incident_problem FOREIGN KEY (institution_id, problem_id)
        REFERENCES problem (institution_id, id),
    CONSTRAINT fk_problem_incident_incident FOREIGN KEY (institution_id, incident_id)
        REFERENCES incident (institution_id, id),
    CONSTRAINT fk_problem_incident_linked_by FOREIGN KEY (institution_id, linked_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_problem_incident_removed_by FOREIGN KEY (institution_id, removed_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_problem_incident_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_problem_incident_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_problem_incident_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_problem_incident_removed CHECK ((removed_at IS NULL) = (removed_by IS NULL))
);

-- An incident is on a problem once at a time. Unlike a case in an incident, it may be on
-- several problems: one outage can have more than one cause behind it.
CREATE UNIQUE INDEX uq_problem_incident_current ON problem_incident (institution_id, problem_id, incident_id)
    WHERE removed_at IS NULL;
CREATE INDEX ix_problem_incident_incident ON problem_incident (institution_id, incident_id)
    WHERE removed_at IS NULL;

ALTER TABLE problem_incident ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON problem_incident TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON problem_incident TO ${appRole};

-- The cases a problem is behind, kept the same way.
CREATE TABLE problem_case (
    id             uuid        NOT NULL DEFAULT uuidv7(),
    institution_id uuid        NOT NULL,
    problem_id     uuid        NOT NULL,
    case_id        uuid        NOT NULL,
    linked_by      uuid        NOT NULL,  -- a membership of this institution
    removed_by     uuid,
    removed_at     timestamptz,
    version        bigint      NOT NULL DEFAULT 0,
    created_at     timestamptz NOT NULL DEFAULT now(),
    created_by     uuid        NOT NULL,
    updated_at     timestamptz NOT NULL DEFAULT now(),
    updated_by     uuid        NOT NULL,
    CONSTRAINT pk_problem_case PRIMARY KEY (id),
    CONSTRAINT fk_problem_case_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_problem_case_problem FOREIGN KEY (institution_id, problem_id)
        REFERENCES problem (institution_id, id),
    CONSTRAINT fk_problem_case_case FOREIGN KEY (institution_id, case_id)
        REFERENCES service_case (institution_id, id),
    CONSTRAINT fk_problem_case_linked_by FOREIGN KEY (institution_id, linked_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_problem_case_removed_by FOREIGN KEY (institution_id, removed_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_problem_case_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_problem_case_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_problem_case_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_problem_case_removed CHECK ((removed_at IS NULL) = (removed_by IS NULL))
);

CREATE UNIQUE INDEX uq_problem_case_current ON problem_case (institution_id, problem_id, case_id)
    WHERE removed_at IS NULL;
CREATE INDEX ix_problem_case_case ON problem_case (institution_id, case_id) WHERE removed_at IS NULL;

ALTER TABLE problem_case ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON problem_case TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON problem_case TO ${appRole};

-- What is to be done about a problem: what, by whom and by when. An action ends by being
-- done, or by being dropped with a reason. It is never deleted.
CREATE TABLE problem_action (
    id             uuid          NOT NULL DEFAULT uuidv7(),
    institution_id uuid          NOT NULL,
    problem_id     uuid          NOT NULL,
    description    varchar(1000) NOT NULL,
    assigned_to    uuid          NOT NULL,  -- the membership of whoever is to do it
    due_on         date          NOT NULL,
    status         varchar(20)   NOT NULL,
    added_by       uuid          NOT NULL,  -- the membership of whoever asked for it
    closed_at      timestamptz,
    closed_by      uuid,                    -- the membership of whoever said it was done or dropped
    closed_note    varchar(1000),           -- what came of it, or why it was dropped
    version        bigint        NOT NULL DEFAULT 0,
    created_at     timestamptz   NOT NULL DEFAULT now(),
    created_by     uuid          NOT NULL,
    updated_at     timestamptz   NOT NULL DEFAULT now(),
    updated_by     uuid          NOT NULL,
    CONSTRAINT pk_problem_action PRIMARY KEY (id),
    CONSTRAINT fk_problem_action_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_problem_action_problem FOREIGN KEY (institution_id, problem_id)
        REFERENCES problem (institution_id, id),
    CONSTRAINT fk_problem_action_assigned_to FOREIGN KEY (institution_id, assigned_to)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_problem_action_added_by FOREIGN KEY (institution_id, added_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_problem_action_closed_by FOREIGN KEY (institution_id, closed_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_problem_action_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_problem_action_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_problem_action_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_problem_action_status CHECK (status IN ('OPEN', 'DONE', 'DROPPED')),
    CONSTRAINT ck_problem_action_description CHECK (description = btrim(description) AND description <> ''),
    -- An open action has not ended. One that ended says when and by whom, and a dropped one
    -- says why.
    CONSTRAINT ck_problem_action_closed CHECK (
        (status = 'OPEN') = (closed_at IS NULL)
        AND (closed_at IS NULL) = (closed_by IS NULL)
        AND (status <> 'OPEN' OR closed_note IS NULL)
        AND (status <> 'DROPPED' OR closed_note IS NOT NULL)
        AND (closed_note IS NULL OR btrim(closed_note) <> ''))
);

CREATE INDEX ix_problem_action_problem ON problem_action (institution_id, problem_id);
CREATE INDEX ix_problem_action_due ON problem_action (institution_id, due_on) WHERE status = 'OPEN';
CREATE INDEX ix_problem_action_assigned_to ON problem_action (institution_id, assigned_to) WHERE status = 'OPEN';

ALTER TABLE problem_action ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON problem_action TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON problem_action TO ${appRole};

-- Everything that happens to a problem, in order: its timeline. Rows are only ever added,
-- never changed or removed.
CREATE TABLE problem_activity (
    id             uuid        NOT NULL DEFAULT uuidv7(),
    institution_id uuid        NOT NULL,
    problem_id     uuid        NOT NULL,
    activity_type  varchar(30) NOT NULL,
    actor          uuid        NOT NULL,   -- the membership of whoever did it
    occurred_at    timestamptz NOT NULL DEFAULT now(),
    from_status    varchar(20),
    to_status      varchar(20),
    note           varchar(4000),          -- what changed, what was said, or the reason given
    CONSTRAINT pk_problem_activity PRIMARY KEY (id),
    CONSTRAINT fk_problem_activity_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_problem_activity_problem FOREIGN KEY (institution_id, problem_id)
        REFERENCES problem (institution_id, id),
    CONSTRAINT fk_problem_activity_actor FOREIGN KEY (institution_id, actor)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT uq_problem_activity_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_problem_activity_type CHECK (activity_type IN (
        'RECORDED', 'DETAILS_CHANGED', 'STATUS_CHANGED', 'ASSIGNED', 'UPDATE',
        'INCIDENT_LINKED', 'INCIDENT_UNLINKED', 'CASE_LINKED', 'CASE_UNLINKED',
        'ACTION_ADDED', 'ACTION_CHANGED', 'ACTION_DONE', 'ACTION_DROPPED', 'WITHDRAWN'))
);

CREATE INDEX ix_problem_activity_problem ON problem_activity (institution_id, problem_id, occurred_at);

ALTER TABLE problem_activity ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON problem_activity TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

-- Read and add only: the timeline of a problem cannot be rewritten.
GRANT SELECT, INSERT ON problem_activity TO ${appRole};
