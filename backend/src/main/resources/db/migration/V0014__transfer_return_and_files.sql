-- The way back, and the paper that goes with a transfer.
--
-- Sending an item back is a transfer of its own, in the opposite direction, that says which
-- transfer it is the return of. When it arrives, who the item was handed back to is written
-- down. Scans of the signed handover note are kept the way scans of letters are (V0011).

ALTER TABLE equipment_transfer
    -- The transfer this one is the way back of, if it is a return.
    ADD COLUMN return_of      uuid,
    -- Who the item was given back to once it was home again, by name.
    ADD COLUMN handed_back_to varchar(200),
    ADD CONSTRAINT fk_equipment_transfer_return_of FOREIGN KEY (institution_id, return_of)
        REFERENCES equipment_transfer (institution_id, id),
    ADD CONSTRAINT ck_equipment_transfer_return_of CHECK (return_of <> id),
    -- Only a return that has arrived can say who the item was handed back to.
    ADD CONSTRAINT ck_equipment_transfer_handed_back CHECK (
        handed_back_to IS NULL
        OR (return_of IS NOT NULL AND received_on IS NOT NULL
            AND handed_back_to = btrim(handed_back_to) AND handed_back_to <> ''));

-- An item is sent back once. A return that was cancelled or entered by mistake does not
-- count, so another can be asked for after it.
CREATE UNIQUE INDEX uq_equipment_transfer_open_return ON equipment_transfer (institution_id, return_of)
    WHERE return_of IS NOT NULL AND status NOT IN ('CANCELLED', 'WITHDRAWN');

CREATE TABLE equipment_transfer_file (
    id               uuid         NOT NULL DEFAULT uuidv7(),
    institution_id   uuid         NOT NULL,
    transfer_id      uuid         NOT NULL,
    -- The name the file is given back under when downloaded. Cleaned when uploaded, and
    -- never used to find the file.
    file_name        varchar(255) NOT NULL,
    -- What the file really is, decided from its content when it was uploaded.
    content_type     varchar(50)  NOT NULL,
    size_bytes       bigint       NOT NULL,
    -- The fingerprint of the content, as 64 hexadecimal characters.
    sha256           varchar(64)  NOT NULL,
    -- Where the file is in the object storage. Never shown to anyone.
    storage_key      varchar(300) NOT NULL,
    uploaded_by      uuid         NOT NULL,  -- a membership of this institution
    -- A file attached by mistake is withdrawn, not deleted.
    withdrawn_by     uuid,
    withdrawn_at     timestamptz,
    withdrawn_reason varchar(500),
    version          bigint       NOT NULL DEFAULT 0,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    created_by       uuid         NOT NULL,
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    updated_by       uuid         NOT NULL,
    CONSTRAINT pk_equipment_transfer_file PRIMARY KEY (id),
    CONSTRAINT fk_equipment_transfer_file_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    -- Each of these pairs the id with the institution, so a file can only ever belong to a
    -- transfer, and be handled by members, of its own institution.
    CONSTRAINT fk_equipment_transfer_file_transfer FOREIGN KEY (institution_id, transfer_id)
        REFERENCES equipment_transfer (institution_id, id),
    CONSTRAINT fk_equipment_transfer_file_uploaded_by FOREIGN KEY (institution_id, uploaded_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_equipment_transfer_file_withdrawn_by FOREIGN KEY (institution_id, withdrawn_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_equipment_transfer_file_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_equipment_transfer_file_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_equipment_transfer_file_institution_id UNIQUE (institution_id, id),
    CONSTRAINT uq_equipment_transfer_file_storage_key UNIQUE (storage_key),
    CONSTRAINT ck_equipment_transfer_file_name CHECK (file_name = btrim(file_name) AND file_name <> ''),
    CONSTRAINT ck_equipment_transfer_file_content_type
        CHECK (content_type IN ('application/pdf', 'image/jpeg', 'image/png')),
    -- From one byte up to 10 MB.
    CONSTRAINT ck_equipment_transfer_file_size CHECK (size_bytes BETWEEN 1 AND 10485760),
    CONSTRAINT ck_equipment_transfer_file_sha256 CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    -- Who, when and why are recorded together or not at all.
    CONSTRAINT ck_equipment_transfer_file_withdrawn
        CHECK ((withdrawn_at IS NULL) = (withdrawn_by IS NULL)
               AND (withdrawn_at IS NULL) = (withdrawn_reason IS NULL)
               AND (withdrawn_reason IS NULL OR btrim(withdrawn_reason) <> ''))
);

-- The same scan is attached to a transfer at most once at a time. It may be attached again
-- after it was withdrawn.
CREATE UNIQUE INDEX uq_equipment_transfer_file_current_content
    ON equipment_transfer_file (institution_id, transfer_id, sha256)
    WHERE withdrawn_at IS NULL;
CREATE INDEX ix_equipment_transfer_file_transfer ON equipment_transfer_file (institution_id, transfer_id);

ALTER TABLE equipment_transfer_file ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON equipment_transfer_file TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON equipment_transfer_file TO ${appRole};

-- A transfer's history also says when its return was asked for, and when a file was attached
-- or withdrawn.
ALTER TABLE equipment_transfer_activity
    DROP CONSTRAINT ck_equipment_transfer_activity_type,
    ADD CONSTRAINT ck_equipment_transfer_activity_type CHECK (activity_type IN (
        'REQUESTED', 'DETAILS_CHANGED', 'DISPATCHED', 'RECEIVED', 'CANCELLED', 'WITHDRAWN',
        'CASE_LINKED', 'CASE_UNLINKED', 'RETURN_REQUESTED', 'FILE_ADDED', 'FILE_WITHDRAWN'));
