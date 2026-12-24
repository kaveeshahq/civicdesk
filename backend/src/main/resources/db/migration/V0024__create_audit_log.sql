-- Phase 8, part G: audit.
--
-- Two logs of who did what and when. One belongs to each institution and holds everything
-- done to its records and its people. The other belongs to the platform and holds what is
-- nobody's institution: signing in and out, and what the Platform Administrators do.
--
-- Both are written at the moment the thing happens, by the part of the application that does
-- it, and are never changed or removed afterwards. The histories kept on each record (a
-- case's timeline, an asset's story) stay what they are; the lines here say the same in one
-- place, so that "everything this person did last week" is one question.

CREATE TABLE audit_event (
    id                uuid          NOT NULL DEFAULT uuidv7(),
    institution_id    uuid          NOT NULL,
    occurred_at       timestamptz   NOT NULL DEFAULT now(),
    -- The membership of whoever did it. Empty when it was done by the platform's
    -- administration, which has no membership: inviting an institution's administrator.
    actor             uuid,
    -- What kind of thing it was done to.
    area              varchar(30)   NOT NULL,
    -- What was done, as the area names it: STATUS_CHANGED, FILE_DOWNLOADED, ROLES_CHANGED.
    action            varchar(60)   NOT NULL,
    -- The record it was done to. Not pointed at with a foreign key: it can be a case, a
    -- letter, a member, a department and so on. Empty for what has no record, such as
    -- downloading a report.
    subject_id        uuid,
    subject_reference varchar(200),  -- as people quote it: IT-2026-0042, a member's email
    summary           varchar(1000) NOT NULL,
    CONSTRAINT pk_audit_event PRIMARY KEY (id),
    CONSTRAINT fk_audit_event_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_audit_event_actor FOREIGN KEY (institution_id, actor)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT uq_audit_event_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_audit_event_area CHECK (area IN (
        'MEMBER', 'STRUCTURE', 'CASE', 'LETTER', 'TRANSFER', 'ASSET', 'INCIDENT', 'PROBLEM',
        'PROCUREMENT', 'REPORT', 'AUDIT')),
    CONSTRAINT ck_audit_event_action CHECK (action ~ '^[A-Z][A-Z0-9_]*$'),
    CONSTRAINT ck_audit_event_summary CHECK (btrim(summary) <> ''),
    CONSTRAINT ck_audit_event_reference CHECK (subject_reference IS NULL OR btrim(subject_reference) <> '')
);

-- The log, newest first.
CREATE INDEX ix_audit_event_time ON audit_event (institution_id, occurred_at DESC, id DESC);

-- Everything one person did.
CREATE INDEX ix_audit_event_actor ON audit_event (institution_id, actor, occurred_at DESC);

-- Everything done to one record.
CREATE INDEX ix_audit_event_subject ON audit_event (institution_id, subject_id, occurred_at DESC)
    WHERE subject_id IS NOT NULL;

-- Everything of one kind.
CREATE INDEX ix_audit_event_area ON audit_event (institution_id, area, occurred_at DESC);

ALTER TABLE audit_event ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON audit_event TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

-- Read and add only. The application cannot change or remove a line, whoever asks.
GRANT SELECT, INSERT ON audit_event TO ${appRole};


-- The platform's own log. It belongs to no institution and holds nothing of any institution's
-- records, so it is not behind the institution fence; only Platform Administrators are shown
-- it.
CREATE TABLE platform_audit_event (
    id                uuid          NOT NULL DEFAULT uuidv7(),
    occurred_at       timestamptz   NOT NULL DEFAULT now(),
    -- The account of whoever did it. Empty when nobody was signed in: a sign-in that failed.
    actor             uuid,
    action            varchar(40)   NOT NULL,
    -- What it was done to: an account (signing in) or an institution.
    subject_type      varchar(20),
    subject_id        uuid,
    subject_reference varchar(254),  -- the account's email, the institution's code
    summary           varchar(1000) NOT NULL,
    -- Where the request came from. Kept for signing in and out only.
    ip_address        varchar(45),
    CONSTRAINT pk_platform_audit_event PRIMARY KEY (id),
    CONSTRAINT fk_platform_audit_event_actor FOREIGN KEY (actor) REFERENCES user_account (id),
    CONSTRAINT ck_platform_audit_event_action CHECK (action IN (
        'SIGNED_IN', 'SIGN_IN_FAILED', 'SIGN_IN_BLOCKED', 'SIGNED_OUT',
        'INSTITUTION_CREATED', 'INSTITUTION_CHANGED', 'INSTITUTION_ACTIVATED', 'INSTITUTION_SUSPENDED',
        'INSTITUTION_REINSTATED', 'INSTITUTION_DEACTIVATED', 'ADMINISTRATOR_INVITED')),
    CONSTRAINT ck_platform_audit_event_subject_type CHECK (subject_type IN ('ACCOUNT', 'INSTITUTION')),
    -- A record is named in full or not at all.
    CONSTRAINT ck_platform_audit_event_subject CHECK ((subject_type IS NULL) = (subject_id IS NULL)),
    CONSTRAINT ck_platform_audit_event_summary CHECK (btrim(summary) <> '')
);

CREATE INDEX ix_platform_audit_event_time ON platform_audit_event (occurred_at DESC, id DESC);

CREATE INDEX ix_platform_audit_event_subject ON platform_audit_event (subject_id, occurred_at DESC)
    WHERE subject_id IS NOT NULL;

GRANT SELECT, INSERT ON platform_audit_event TO ${appRole};
