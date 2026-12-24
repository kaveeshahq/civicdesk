-- Procurement requests: asking for something to be bought, such as equipment, a software
-- licence or a repair, with the reason for it and the quotations suppliers gave. CivicDesk
-- follows the request; it does not replace procurement regulations or the accounts.
-- Institution-owned, following the pattern in V0003.

CREATE TABLE procurement_request (
    id               uuid          NOT NULL DEFAULT uuidv7(),
    institution_id   uuid          NOT NULL,
    -- What people quote, such as PR-2026-0003. Per institution, starting again each year.
    request_number   varchar(20)   NOT NULL,
    status           varchar(20)   NOT NULL,
    kind             varchar(20)   NOT NULL,
    title            varchar(200)  NOT NULL,
    justification    varchar(4000) NOT NULL,  -- why it is needed
    department_id    uuid          NOT NULL,  -- the department it is for
    needed_by        date,
    case_id          uuid,                    -- the case it came from, if any
    asset_id         uuid,                    -- the asset being repaired or replaced, if any
    requested_by     uuid          NOT NULL,  -- the membership of whoever asks
    submitted_at     timestamptz,             -- when it was handed in; empty while it is a draft
    cancelled_reason varchar(500),
    version          bigint        NOT NULL DEFAULT 0,
    created_at       timestamptz   NOT NULL DEFAULT now(),
    created_by       uuid          NOT NULL,
    updated_at       timestamptz   NOT NULL DEFAULT now(),
    updated_by       uuid          NOT NULL,
    CONSTRAINT pk_procurement_request PRIMARY KEY (id),
    CONSTRAINT fk_procurement_request_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    -- Paired with institution_id, so a request cannot name a department, case, asset or member
    -- of another institution.
    CONSTRAINT fk_procurement_request_department FOREIGN KEY (institution_id, department_id)
        REFERENCES department (institution_id, id),
    CONSTRAINT fk_procurement_request_case FOREIGN KEY (institution_id, case_id)
        REFERENCES service_case (institution_id, id),
    CONSTRAINT fk_procurement_request_asset FOREIGN KEY (institution_id, asset_id)
        REFERENCES asset (institution_id, id),
    CONSTRAINT fk_procurement_request_requested_by FOREIGN KEY (institution_id, requested_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_procurement_request_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_procurement_request_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_procurement_request_institution_id UNIQUE (institution_id, id),
    CONSTRAINT uq_procurement_request_number UNIQUE (institution_id, request_number),
    CONSTRAINT ck_procurement_request_status CHECK (status IN ('DRAFT', 'SUBMITTED', 'CANCELLED')),
    CONSTRAINT ck_procurement_request_kind CHECK (kind IN ('EQUIPMENT', 'SOFTWARE', 'REPAIR_SERVICE', 'OTHER')),
    CONSTRAINT ck_procurement_request_title CHECK (title = btrim(title) AND title <> ''),
    CONSTRAINT ck_procurement_request_justification CHECK (btrim(justification) <> ''),
    -- A draft has not been handed in; a submitted request says when it was. A cancelled one
    -- keeps whatever it said, so it shows whether it was ever handed in.
    CONSTRAINT ck_procurement_request_submitted CHECK (
        (status <> 'DRAFT' OR submitted_at IS NULL)
        AND (status <> 'SUBMITTED' OR submitted_at IS NOT NULL)),
    -- Exactly the cancelled requests give a reason.
    CONSTRAINT ck_procurement_request_cancelled_reason CHECK (
        (status = 'CANCELLED') = (cancelled_reason IS NOT NULL)
        AND (cancelled_reason IS NULL OR btrim(cancelled_reason) <> ''))
);

CREATE INDEX ix_procurement_request_status ON procurement_request (institution_id, status);
CREATE INDEX ix_procurement_request_department ON procurement_request (institution_id, department_id);
CREATE INDEX ix_procurement_request_requested_by ON procurement_request (institution_id, requested_by);
CREATE INDEX ix_procurement_request_case ON procurement_request (institution_id, case_id) WHERE case_id IS NOT NULL;
CREATE INDEX ix_procurement_request_asset ON procurement_request (institution_id, asset_id)
    WHERE asset_id IS NOT NULL;

ALTER TABLE procurement_request ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON procurement_request TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON procurement_request TO ${appRole};

-- One counter per institution and year, like the counters for case numbers.
CREATE TABLE procurement_request_number (
    institution_id uuid    NOT NULL,
    year           integer NOT NULL,
    last_number    integer NOT NULL,
    CONSTRAINT pk_procurement_request_number PRIMARY KEY (institution_id, year),
    CONSTRAINT fk_procurement_request_number_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT ck_procurement_request_number CHECK (last_number > 0)
);

ALTER TABLE procurement_request_number ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON procurement_request_number TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON procurement_request_number TO ${appRole};

-- What a request asks for, line by line: what, how many, and what one is thought to cost.
-- A line taken off a draft is marked as removed, not deleted.
CREATE TABLE procurement_item (
    id                   uuid           NOT NULL DEFAULT uuidv7(),
    institution_id       uuid           NOT NULL,
    request_id           uuid           NOT NULL,
    line_number          int            NOT NULL,  -- 1 for the first line
    description          varchar(500)   NOT NULL,
    quantity             int            NOT NULL,
    estimated_unit_price numeric(14, 2) NOT NULL,  -- in rupees
    removed_by           uuid,
    removed_at           timestamptz,
    version              bigint         NOT NULL DEFAULT 0,
    created_at           timestamptz    NOT NULL DEFAULT now(),
    created_by           uuid           NOT NULL,
    updated_at           timestamptz    NOT NULL DEFAULT now(),
    updated_by           uuid           NOT NULL,
    CONSTRAINT pk_procurement_item PRIMARY KEY (id),
    CONSTRAINT fk_procurement_item_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_procurement_item_request FOREIGN KEY (institution_id, request_id)
        REFERENCES procurement_request (institution_id, id),
    CONSTRAINT fk_procurement_item_removed_by FOREIGN KEY (institution_id, removed_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_procurement_item_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_procurement_item_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_procurement_item_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_procurement_item_line_number CHECK (line_number > 0),
    CONSTRAINT ck_procurement_item_description CHECK (description = btrim(description) AND description <> ''),
    CONSTRAINT ck_procurement_item_quantity CHECK (quantity > 0),
    CONSTRAINT ck_procurement_item_price CHECK (estimated_unit_price >= 0),
    CONSTRAINT ck_procurement_item_removed CHECK ((removed_at IS NULL) = (removed_by IS NULL))
);

-- A request has one line with each number at a time.
CREATE UNIQUE INDEX uq_procurement_item_current ON procurement_item (institution_id, request_id, line_number)
    WHERE removed_at IS NULL;

ALTER TABLE procurement_item ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON procurement_item TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON procurement_item TO ${appRole};

-- What a supplier offered for a request. One added by mistake is withdrawn, not deleted. One
-- quotation per request can be marked as the one to go with.
CREATE TABLE procurement_quotation (
    id                 uuid           NOT NULL DEFAULT uuidv7(),
    institution_id     uuid           NOT NULL,
    request_id         uuid           NOT NULL,
    supplier           varchar(200)   NOT NULL,
    supplier_reference varchar(100),             -- the number the supplier put on it
    quoted_on          date           NOT NULL,
    amount             numeric(14, 2) NOT NULL,  -- the whole offer, in rupees
    valid_until        date,
    note               varchar(1000),
    added_by           uuid           NOT NULL,  -- a membership of this institution
    recommended        boolean        NOT NULL DEFAULT false,
    recommended_reason varchar(1000),            -- why this one, when it is not the cheapest
    withdrawn_by       uuid,
    withdrawn_at       timestamptz,
    withdrawn_reason   varchar(500),
    version            bigint         NOT NULL DEFAULT 0,
    created_at         timestamptz    NOT NULL DEFAULT now(),
    created_by         uuid           NOT NULL,
    updated_at         timestamptz    NOT NULL DEFAULT now(),
    updated_by         uuid           NOT NULL,
    CONSTRAINT pk_procurement_quotation PRIMARY KEY (id),
    CONSTRAINT fk_procurement_quotation_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_procurement_quotation_request FOREIGN KEY (institution_id, request_id)
        REFERENCES procurement_request (institution_id, id),
    CONSTRAINT fk_procurement_quotation_added_by FOREIGN KEY (institution_id, added_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_procurement_quotation_withdrawn_by FOREIGN KEY (institution_id, withdrawn_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_procurement_quotation_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_procurement_quotation_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_procurement_quotation_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_procurement_quotation_supplier CHECK (supplier = btrim(supplier) AND supplier <> ''),
    CONSTRAINT ck_procurement_quotation_reference
        CHECK (supplier_reference IS NULL OR btrim(supplier_reference) <> ''),
    CONSTRAINT ck_procurement_quotation_amount CHECK (amount > 0),
    -- An offer is not valid until a day before it was made.
    CONSTRAINT ck_procurement_quotation_valid_until CHECK (valid_until IS NULL OR valid_until >= quoted_on),
    CONSTRAINT ck_procurement_quotation_note CHECK (note IS NULL OR btrim(note) <> ''),
    -- Only the recommended quotation gives a reason for being recommended, and a withdrawn
    -- quotation is not recommended.
    CONSTRAINT ck_procurement_quotation_recommended CHECK (
        (recommended OR recommended_reason IS NULL)
        AND (recommended_reason IS NULL OR btrim(recommended_reason) <> '')
        AND (NOT recommended OR withdrawn_at IS NULL)),
    -- Who, when and why are recorded together or not at all.
    CONSTRAINT ck_procurement_quotation_withdrawn
        CHECK ((withdrawn_at IS NULL) = (withdrawn_by IS NULL)
               AND (withdrawn_at IS NULL) = (withdrawn_reason IS NULL)
               AND (withdrawn_reason IS NULL OR btrim(withdrawn_reason) <> ''))
);

CREATE INDEX ix_procurement_quotation_request ON procurement_quotation (institution_id, request_id);
-- A request recommends at most one quotation.
CREATE UNIQUE INDEX uq_procurement_quotation_recommended ON procurement_quotation (institution_id, request_id)
    WHERE recommended;

ALTER TABLE procurement_quotation ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON procurement_quotation TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON procurement_quotation TO ${appRole};

-- The scanned copy of a quotation. What the file is and where it is kept; the content itself is
-- in the file storage. The rules are those of the scans of letters and transfers.
CREATE TABLE procurement_quotation_file (
    id               uuid         NOT NULL DEFAULT uuidv7(),
    institution_id   uuid         NOT NULL,
    quotation_id     uuid         NOT NULL,
    file_name        varchar(255) NOT NULL,
    content_type     varchar(50)  NOT NULL,
    size_bytes       bigint       NOT NULL,
    sha256           varchar(64)  NOT NULL,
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
    CONSTRAINT pk_procurement_quotation_file PRIMARY KEY (id),
    CONSTRAINT fk_procurement_quotation_file_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_procurement_quotation_file_quotation FOREIGN KEY (institution_id, quotation_id)
        REFERENCES procurement_quotation (institution_id, id),
    CONSTRAINT fk_procurement_quotation_file_uploaded_by FOREIGN KEY (institution_id, uploaded_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_procurement_quotation_file_withdrawn_by FOREIGN KEY (institution_id, withdrawn_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_procurement_quotation_file_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_procurement_quotation_file_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_procurement_quotation_file_institution_id UNIQUE (institution_id, id),
    CONSTRAINT uq_procurement_quotation_file_storage_key UNIQUE (storage_key),
    CONSTRAINT ck_procurement_quotation_file_name CHECK (file_name = btrim(file_name) AND file_name <> ''),
    CONSTRAINT ck_procurement_quotation_file_content_type
        CHECK (content_type IN ('application/pdf', 'image/jpeg', 'image/png')),
    -- From one byte up to 10 MB.
    CONSTRAINT ck_procurement_quotation_file_size CHECK (size_bytes BETWEEN 1 AND 10485760),
    CONSTRAINT ck_procurement_quotation_file_sha256 CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_procurement_quotation_file_withdrawn
        CHECK ((withdrawn_at IS NULL) = (withdrawn_by IS NULL)
               AND (withdrawn_at IS NULL) = (withdrawn_reason IS NULL)
               AND (withdrawn_reason IS NULL OR btrim(withdrawn_reason) <> ''))
);

-- The same scan is on a quotation at most once at a time.
CREATE UNIQUE INDEX uq_procurement_quotation_file_current_content
    ON procurement_quotation_file (institution_id, quotation_id, sha256)
    WHERE withdrawn_at IS NULL;
CREATE INDEX ix_procurement_quotation_file_quotation ON procurement_quotation_file (institution_id, quotation_id);

ALTER TABLE procurement_quotation_file ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON procurement_quotation_file TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON procurement_quotation_file TO ${appRole};

-- Everything that happens to a request, in order: its timeline. Rows are only ever added,
-- never changed or removed.
CREATE TABLE procurement_activity (
    id             uuid        NOT NULL DEFAULT uuidv7(),
    institution_id uuid        NOT NULL,
    request_id     uuid        NOT NULL,
    activity_type  varchar(30) NOT NULL,
    actor          uuid        NOT NULL,  -- a membership of this institution
    occurred_at    timestamptz NOT NULL DEFAULT now(),
    from_status    varchar(20),
    to_status      varchar(20),
    note           varchar(4000),
    CONSTRAINT pk_procurement_activity PRIMARY KEY (id),
    CONSTRAINT fk_procurement_activity_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_procurement_activity_request FOREIGN KEY (institution_id, request_id)
        REFERENCES procurement_request (institution_id, id),
    CONSTRAINT fk_procurement_activity_actor FOREIGN KEY (institution_id, actor)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT uq_procurement_activity_institution_id UNIQUE (institution_id, id),
    CONSTRAINT ck_procurement_activity_type CHECK (activity_type IN (
        'RECORDED', 'DETAILS_CHANGED', 'STATUS_CHANGED',
        'QUOTATION_ADDED', 'QUOTATION_CHANGED', 'QUOTATION_WITHDRAWN',
        'QUOTATION_RECOMMENDED', 'RECOMMENDATION_REMOVED', 'FILE_ADDED', 'FILE_WITHDRAWN'))
);

CREATE INDEX ix_procurement_activity_request ON procurement_activity (institution_id, request_id, occurred_at, id);

ALTER TABLE procurement_activity ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON procurement_activity TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT ON procurement_activity TO ${appRole};

-- A case's timeline also says what happened to a procurement request that came from it. The
-- entry describes the request in words; it holds no reference to it, so cases do not depend
-- on procurement.
ALTER TABLE service_case_activity
    DROP CONSTRAINT ck_case_activity_type,
    ADD CONSTRAINT ck_case_activity_type CHECK (activity_type IN (
        'REPORTED', 'DETAILS_CHANGED', 'STATUS_CHANGED', 'ASSIGNED', 'NEXT_ACTION_CHANGED', 'COMMENT',
        'LETTER_LINKED', 'LETTER_UNLINKED', 'LETTER_SENT', 'LETTER_WITHDRAWN',
        'TRANSFER_LINKED', 'TRANSFER_UNLINKED', 'TRANSFER_DISPATCHED', 'TRANSFER_RECEIVED',
        'TRANSFER_CORRECTED', 'TRANSFER_CANCELLED', 'TRANSFER_WITHDRAWN',
        'INCIDENT_LINKED', 'INCIDENT_UNLINKED', 'INCIDENT_MITIGATED', 'INCIDENT_RESOLVED', 'INCIDENT_REOPENED',
        'INCIDENT_WITHDRAWN',
        'PROCUREMENT_SUBMITTED', 'PROCUREMENT_RETURNED', 'PROCUREMENT_CANCELLED'));
