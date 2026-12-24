-- Phase 8, part E: notifications and reminders.
--
-- A notification tells one member that something happened to a record they have to do with, or
-- reminds them that something is waiting. It is written by the part of the application the
-- record belongs to, at the moment the thing happens, and from then on only its "read" mark
-- ever changes.

CREATE TABLE notification (
    id                uuid         NOT NULL DEFAULT uuidv7(),
    institution_id    uuid         NOT NULL,
    recipient         uuid         NOT NULL,  -- a membership of this institution
    kind              varchar(40)  NOT NULL,
    -- What it is about. The record itself is not pointed at with a foreign key: it can be a
    -- case, a transfer, an incident, a problem, a procurement request or an asset.
    subject_type      varchar(30)  NOT NULL,
    subject_id        uuid         NOT NULL,
    subject_reference varchar(50)  NOT NULL,  -- as people quote it: IT-2026-0042, PR-2026-0003
    -- The part of the record it is about, where a record holds several things that can each
    -- wait: one corrective action of a problem. Empty when it is about the record as a whole.
    subject_part_id   uuid,
    message           varchar(500) NOT NULL,
    -- Whoever did what the notification tells of. Empty for a reminder: nobody did anything,
    -- which is the point.
    actor             uuid,
    occurred_at       timestamptz  NOT NULL DEFAULT now(),
    read_at           timestamptz,
    CONSTRAINT pk_notification PRIMARY KEY (id),
    CONSTRAINT fk_notification_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_notification_recipient FOREIGN KEY (institution_id, recipient)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_notification_actor FOREIGN KEY (institution_id, actor)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT uq_notification_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_notification_kind CHECK (kind IN (
        'CASE_REPORTED', 'CASE_ASSIGNED', 'CASE_STATUS_CHANGED', 'CASE_COMMENTED', 'CASE_APPROVAL_NEEDED',
        'CASE_STALE',
        'TRANSFER_DISPATCHED', 'TRANSFER_RECEIVED', 'TRANSFER_NOT_RECEIVED',
        'MAJOR_INCIDENT_DECLARED', 'MAJOR_INCIDENT_RESOLVED',
        'ACTION_ASSIGNED', 'ACTION_DUE_SOON', 'ACTION_OVERDUE',
        'PROCUREMENT_SUBMITTED', 'PROCUREMENT_DEPARTMENT_APPROVED', 'PROCUREMENT_APPROVED',
        'PROCUREMENT_REJECTED', 'PROCUREMENT_RETURNED', 'PROCUREMENT_RECEIVED',
        'PROCUREMENT_DECISION_WAITING', 'PROCUREMENT_ORDER_OVERDUE',
        'WARRANTY_ENDING')),
    CONSTRAINT ck_notification_subject_type CHECK (subject_type IN (
        'CASE', 'TRANSFER', 'INCIDENT', 'PROBLEM', 'PROCUREMENT_REQUEST', 'ASSET')),
    CONSTRAINT ck_notification_subject_reference CHECK (btrim(subject_reference) <> ''),
    CONSTRAINT ck_notification_message CHECK (btrim(message) <> ''),
    -- Nobody is told about what they did themselves.
    CONSTRAINT ck_notification_not_own CHECK (actor IS NULL OR actor <> recipient)
);

-- A member's inbox, newest first.
CREATE INDEX ix_notification_inbox ON notification (institution_id, recipient, occurred_at DESC, id DESC);

-- How many they have not read yet.
CREATE INDEX ix_notification_unread ON notification (institution_id, recipient) WHERE read_at IS NULL;

-- Whether somebody was already reminded of the same thing lately.
CREATE INDEX ix_notification_subject ON notification (institution_id, subject_id, kind, occurred_at);

ALTER TABLE notification ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON notification TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

-- Written once; afterwards the application can mark it as read and nothing else.
GRANT SELECT, INSERT ON notification TO ${appRole};
GRANT UPDATE (read_at) ON notification TO ${appRole};
