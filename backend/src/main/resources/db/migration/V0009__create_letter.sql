-- The correspondence register: the official letters an institution receives and sends.
-- CivicDesk records that a letter exists and follows what happens to it. It does not write
-- letters or replace the official process. Institution-owned, following the pattern in V0003.

CREATE TABLE letter (
    id               uuid          NOT NULL DEFAULT uuidv7(),
    institution_id   uuid          NOT NULL,
    -- CivicDesk's own entry number, such as IN-2026-0007 or OUT-2026-0012, like the serial
    -- number in a paper inward or outward register. Per institution, starting again each year.
    register_number  varchar(20)   NOT NULL,
    direction        varchar(10)   NOT NULL,
    status           varchar(20)   NOT NULL,
    -- The official reference written on the letter, such as BOR/IT/2026/118. It belongs to
    -- whoever wrote the letter and is typed in, never generated. Several letters from one
    -- file may carry the same reference, so it is not unique.
    reference_number varchar(100),
    subject          varchar(300)  NOT NULL,
    letter_date      date          NOT NULL, -- the date written on the letter
    -- Who the letter is from (incoming) or to (outgoing), in words.
    correspondent    varchar(200)  NOT NULL,
    received_on      date,                   -- incoming: the day it arrived
    sent_on          date,                   -- outgoing: the day it left
    delivery_method  varchar(20),            -- how it arrived or left
    summary          varchar(2000),
    withdrawn_reason varchar(500),
    recorded_by      uuid          NOT NULL, -- a membership of this institution
    version          bigint        NOT NULL DEFAULT 0,
    created_at       timestamptz   NOT NULL DEFAULT now(),
    created_by       uuid          NOT NULL,
    updated_at       timestamptz   NOT NULL DEFAULT now(),
    updated_by       uuid          NOT NULL,
    CONSTRAINT pk_letter PRIMARY KEY (id),
    CONSTRAINT fk_letter_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_letter_recorded_by FOREIGN KEY (institution_id, recorded_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_letter_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_letter_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_letter_institution_id UNIQUE (institution_id, id),
    CONSTRAINT uq_letter_register_number UNIQUE (institution_id, register_number),
    CONSTRAINT ck_letter_direction CHECK (direction IN ('INCOMING', 'OUTGOING')),
    -- An incoming letter has been received. An outgoing letter is prepared, then sent.
    -- Either can be withdrawn if it was recorded by mistake.
    CONSTRAINT ck_letter_status CHECK (
        (direction = 'INCOMING' AND status IN ('RECEIVED', 'WITHDRAWN'))
        OR (direction = 'OUTGOING' AND status IN ('PREPARED', 'SENT', 'WITHDRAWN'))),
    CONSTRAINT ck_letter_delivery_method
        CHECK (delivery_method IN ('POST', 'BY_HAND', 'EMAIL', 'FAX', 'OTHER')),
    CONSTRAINT ck_letter_reference
        CHECK (reference_number IS NULL OR (reference_number = btrim(reference_number) AND reference_number <> '')),
    -- A letter the institution writes always carries its own reference.
    CONSTRAINT ck_letter_outgoing_reference CHECK (direction <> 'OUTGOING' OR reference_number IS NOT NULL),
    CONSTRAINT ck_letter_subject CHECK (subject = btrim(subject) AND subject <> ''),
    CONSTRAINT ck_letter_correspondent CHECK (correspondent = btrim(correspondent) AND correspondent <> ''),
    CONSTRAINT ck_letter_summary CHECK (summary IS NULL OR btrim(summary) <> ''),
    -- Every incoming letter has the day it arrived, and only an incoming letter does.
    CONSTRAINT ck_letter_received_on CHECK ((direction = 'INCOMING') = (received_on IS NOT NULL)),
    -- Only an outgoing letter is sent; a sent one has the day it left, a prepared one does not yet.
    CONSTRAINT ck_letter_sent_on CHECK (
        (direction = 'OUTGOING' OR sent_on IS NULL)
        AND (status <> 'SENT' OR sent_on IS NOT NULL)
        AND (status <> 'PREPARED' OR sent_on IS NULL)),
    CONSTRAINT ck_letter_withdrawn_reason
        CHECK ((status = 'WITHDRAWN') = (withdrawn_reason IS NOT NULL)
               AND (withdrawn_reason IS NULL OR btrim(withdrawn_reason) <> ''))
);

CREATE INDEX ix_letter_direction_status ON letter (institution_id, direction, status);
CREATE INDEX ix_letter_letter_date ON letter (institution_id, letter_date);

ALTER TABLE letter ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON letter TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON letter TO ${appRole};

-- The last register number handed out, per institution, direction and year. A new letter takes
-- the next one inside its own transaction, so numbers are never repeated and never skipped.
CREATE TABLE letter_register_number (
    institution_id uuid        NOT NULL,
    direction      varchar(10) NOT NULL,
    year           integer     NOT NULL,
    last_number    integer     NOT NULL,
    CONSTRAINT pk_letter_register_number PRIMARY KEY (institution_id, direction, year),
    CONSTRAINT fk_letter_register_number_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT ck_letter_register_number_direction CHECK (direction IN ('INCOMING', 'OUTGOING')),
    CONSTRAINT ck_letter_register_number CHECK (last_number > 0)
);

ALTER TABLE letter_register_number ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON letter_register_number TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON letter_register_number TO ${appRole};

-- Everything that happens to a letter's entry in the register, in order: it was recorded,
-- corrected, sent, withdrawn. Rows are only ever added, never changed or removed.
CREATE TABLE letter_activity (
    id             uuid        NOT NULL DEFAULT uuidv7(),
    institution_id uuid        NOT NULL,
    letter_id      uuid        NOT NULL,
    activity_type  varchar(30) NOT NULL,
    actor          uuid        NOT NULL,   -- the membership of whoever did it
    occurred_at    timestamptz NOT NULL DEFAULT now(),
    note           varchar(4000),          -- what changed, or the reason given
    CONSTRAINT pk_letter_activity PRIMARY KEY (id),
    CONSTRAINT fk_letter_activity_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_letter_activity_letter FOREIGN KEY (institution_id, letter_id)
        REFERENCES letter (institution_id, id),
    CONSTRAINT fk_letter_activity_actor FOREIGN KEY (institution_id, actor)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT uq_letter_activity_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_letter_activity_type
        CHECK (activity_type IN ('RECORDED', 'DETAILS_CHANGED', 'SENT', 'WITHDRAWN'))
);

CREATE INDEX ix_letter_activity_letter ON letter_activity (institution_id, letter_id, occurred_at);

ALTER TABLE letter_activity ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON letter_activity TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

-- Read and add only: the history of a letter's entry cannot be rewritten.
GRANT SELECT, INSERT ON letter_activity TO ${appRole};
