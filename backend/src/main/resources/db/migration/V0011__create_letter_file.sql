-- Scanned copies of letters. The file itself is kept in the object storage; this table says
-- which letter it belongs to, what it is and where it is kept. Institution-owned, following
-- the pattern in V0003.

CREATE TABLE letter_file (
    id               uuid         NOT NULL DEFAULT uuidv7(),
    institution_id   uuid         NOT NULL,
    letter_id        uuid         NOT NULL,
    -- The name the file is given back under when downloaded. Cleaned when uploaded, and
    -- never used to find the file.
    file_name        varchar(255) NOT NULL,
    -- What the file really is, decided from its content when it was uploaded and not from
    -- what the sender called it.
    content_type     varchar(50)  NOT NULL,
    size_bytes       bigint       NOT NULL,
    -- The fingerprint of the content, as 64 hexadecimal characters. Shows that a file is
    -- still what was uploaded, and stops the same scan being attached to a letter twice.
    sha256           varchar(64)  NOT NULL,
    -- Where the file is in the object storage. Never shown to anyone.
    storage_key      varchar(300) NOT NULL,
    uploaded_by      uuid         NOT NULL,  -- a membership of this institution
    -- A file attached by mistake is withdrawn, not deleted: the row stays, marked with who
    -- withdrew it, when and why, and the file can no longer be downloaded.
    withdrawn_by     uuid,
    withdrawn_at     timestamptz,
    withdrawn_reason varchar(500),
    version          bigint       NOT NULL DEFAULT 0,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    created_by       uuid         NOT NULL,
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    updated_by       uuid         NOT NULL,
    CONSTRAINT pk_letter_file PRIMARY KEY (id),
    CONSTRAINT fk_letter_file_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    -- Each of these pairs the id with the institution, so a file can only ever belong to a
    -- letter, and be handled by members, of its own institution.
    CONSTRAINT fk_letter_file_letter FOREIGN KEY (institution_id, letter_id)
        REFERENCES letter (institution_id, id),
    CONSTRAINT fk_letter_file_uploaded_by FOREIGN KEY (institution_id, uploaded_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_letter_file_withdrawn_by FOREIGN KEY (institution_id, withdrawn_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_letter_file_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_letter_file_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_letter_file_institution_id UNIQUE (institution_id, id),
    CONSTRAINT uq_letter_file_storage_key UNIQUE (storage_key),
    CONSTRAINT ck_letter_file_name CHECK (file_name = btrim(file_name) AND file_name <> ''),
    CONSTRAINT ck_letter_file_content_type
        CHECK (content_type IN ('application/pdf', 'image/jpeg', 'image/png')),
    -- From one byte up to 10 MB.
    CONSTRAINT ck_letter_file_size CHECK (size_bytes BETWEEN 1 AND 10485760),
    CONSTRAINT ck_letter_file_sha256 CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    -- Who, when and why are recorded together or not at all.
    CONSTRAINT ck_letter_file_withdrawn
        CHECK ((withdrawn_at IS NULL) = (withdrawn_by IS NULL)
               AND (withdrawn_at IS NULL) = (withdrawn_reason IS NULL)
               AND (withdrawn_reason IS NULL OR btrim(withdrawn_reason) <> ''))
);

-- The same scan is attached to a letter at most once at a time. It may be attached again
-- after it was withdrawn.
CREATE UNIQUE INDEX uq_letter_file_current_content ON letter_file (institution_id, letter_id, sha256)
    WHERE withdrawn_at IS NULL;
CREATE INDEX ix_letter_file_letter ON letter_file (institution_id, letter_id);

ALTER TABLE letter_file ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON letter_file TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON letter_file TO ${appRole};

-- A letter's history also says when a file was attached and when one was withdrawn.
ALTER TABLE letter_activity
    DROP CONSTRAINT ck_letter_activity_type,
    ADD CONSTRAINT ck_letter_activity_type CHECK (activity_type IN (
        'RECORDED', 'DETAILS_CHANGED', 'SENT', 'WITHDRAWN', 'CASE_LINKED', 'CASE_UNLINKED',
        'FILE_ADDED', 'FILE_WITHDRAWN'));
