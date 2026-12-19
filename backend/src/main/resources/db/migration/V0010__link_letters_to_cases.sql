-- Letters are linked to the cases they are about. One letter can concern several cases (a
-- single letter may ask for three computers), and a case usually gathers several letters.

CREATE TABLE letter_case_link (
    id             uuid        NOT NULL DEFAULT uuidv7(),
    institution_id uuid        NOT NULL,
    letter_id      uuid        NOT NULL,
    case_id        uuid        NOT NULL,
    linked_by      uuid        NOT NULL,  -- a membership of this institution
    -- A link made by mistake is taken off, not deleted: the row stays, marked with who
    -- removed it and when.
    removed_by     uuid,
    removed_at     timestamptz,
    version        bigint      NOT NULL DEFAULT 0,
    created_at     timestamptz NOT NULL DEFAULT now(),
    created_by     uuid        NOT NULL,
    updated_at     timestamptz NOT NULL DEFAULT now(),
    updated_by     uuid        NOT NULL,
    CONSTRAINT pk_letter_case_link PRIMARY KEY (id),
    CONSTRAINT fk_letter_case_link_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    -- Each of these pairs the id with the institution, so a letter can only ever be linked
    -- to a case of its own institution.
    CONSTRAINT fk_letter_case_link_letter FOREIGN KEY (institution_id, letter_id)
        REFERENCES letter (institution_id, id),
    CONSTRAINT fk_letter_case_link_case FOREIGN KEY (institution_id, case_id)
        REFERENCES service_case (institution_id, id),
    CONSTRAINT fk_letter_case_link_linked_by FOREIGN KEY (institution_id, linked_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_letter_case_link_removed_by FOREIGN KEY (institution_id, removed_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_letter_case_link_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_letter_case_link_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_letter_case_link_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_letter_case_link_removed CHECK ((removed_at IS NULL) = (removed_by IS NULL))
);

-- A letter is linked to a case at most once at a time. It may be linked again after the
-- link was removed.
CREATE UNIQUE INDEX uq_letter_case_link_current ON letter_case_link (institution_id, letter_id, case_id)
    WHERE removed_at IS NULL;
CREATE INDEX ix_letter_case_link_case ON letter_case_link (institution_id, case_id) WHERE removed_at IS NULL;

ALTER TABLE letter_case_link ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON letter_case_link TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON letter_case_link TO ${appRole};

-- A letter's history also says when it was linked to a case and when a link was removed.
ALTER TABLE letter_activity
    DROP CONSTRAINT ck_letter_activity_type,
    ADD CONSTRAINT ck_letter_activity_type CHECK (activity_type IN (
        'RECORDED', 'DETAILS_CHANGED', 'SENT', 'WITHDRAWN', 'CASE_LINKED', 'CASE_UNLINKED'));

-- A case's timeline also says what happened to its letters. The entry describes the letter
-- in words; it holds no reference to the letter, so cases do not depend on correspondence.
ALTER TABLE service_case_activity
    DROP CONSTRAINT ck_case_activity_type,
    ADD CONSTRAINT ck_case_activity_type CHECK (activity_type IN (
        'REPORTED', 'DETAILS_CHANGED', 'STATUS_CHANGED', 'ASSIGNED', 'NEXT_ACTION_CHANGED', 'COMMENT',
        'LETTER_LINKED', 'LETTER_UNLINKED', 'LETTER_SENT', 'LETTER_WITHDRAWN'));
