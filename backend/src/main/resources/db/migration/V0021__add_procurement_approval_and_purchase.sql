-- Procurement, second part: what becomes of a request after it is handed in. The department
-- it is for approves it, then the institution does; it is ordered, received and closed, or it
-- is rejected on the way. What arrived is entered in the asset register, and the request
-- remembers which assets came of it.

-- So that a request can point at one of its own quotations and items, and at no other's.
ALTER TABLE procurement_quotation
    ADD CONSTRAINT uq_procurement_quotation_request UNIQUE (institution_id, request_id, id);

ALTER TABLE procurement_item
    ADD CONSTRAINT uq_procurement_item_request UNIQUE (institution_id, request_id, id);

ALTER TABLE procurement_request
    -- The first step: a manager of the department the request is for.
    ADD COLUMN department_approved_by   uuid,
    ADD COLUMN department_approved_at   timestamptz,
    ADD COLUMN department_approval_note varchar(500),
    -- The final step. It is given on one quotation, and remembers the amount as it stood.
    ADD COLUMN approved_by              uuid,
    ADD COLUMN approved_at              timestamptz,
    ADD COLUMN approval_note            varchar(500),
    ADD COLUMN approved_quotation_id    uuid,
    ADD COLUMN approved_amount          numeric(14, 2),
    ADD COLUMN rejected_by              uuid,
    ADD COLUMN rejected_at              timestamptz,
    ADD COLUMN rejected_reason          varchar(500),
    ADD COLUMN order_reference          varchar(100),  -- the purchase order, as the institution numbers it
    ADD COLUMN ordered_on               date,
    ADD COLUMN expected_on              date,          -- when the supplier is to deliver
    ADD COLUMN received_on              date,
    ADD COLUMN receipt_reference        varchar(100),  -- a delivery note, invoice or goods received note
    ADD COLUMN closing_note             varchar(500),
    ADD CONSTRAINT fk_procurement_request_department_approved_by FOREIGN KEY (institution_id, department_approved_by)
        REFERENCES institution_membership (institution_id, id),
    ADD CONSTRAINT fk_procurement_request_approved_by FOREIGN KEY (institution_id, approved_by)
        REFERENCES institution_membership (institution_id, id),
    ADD CONSTRAINT fk_procurement_request_rejected_by FOREIGN KEY (institution_id, rejected_by)
        REFERENCES institution_membership (institution_id, id),
    -- Paired with the request's own id: only a quotation of this request can be approved.
    ADD CONSTRAINT fk_procurement_request_approved_quotation FOREIGN KEY (institution_id, id, approved_quotation_id)
        REFERENCES procurement_quotation (institution_id, request_id, id),
    DROP CONSTRAINT ck_procurement_request_status,
    ADD CONSTRAINT ck_procurement_request_status CHECK (status IN (
        'DRAFT', 'SUBMITTED', 'DEPARTMENT_APPROVED', 'APPROVED', 'ORDERED', 'RECEIVED', 'CLOSED',
        'REJECTED', 'CANCELLED')),
    -- A draft has not been handed in; everything further on was. A cancelled request keeps
    -- whatever it said, so it shows how far it had come.
    DROP CONSTRAINT ck_procurement_request_submitted,
    ADD CONSTRAINT ck_procurement_request_submitted CHECK (
        (status <> 'DRAFT' OR submitted_at IS NULL)
        AND (status IN ('DRAFT', 'CANCELLED') OR submitted_at IS NOT NULL)),
    ADD CONSTRAINT ck_procurement_request_department_approval CHECK (
        (department_approved_by IS NULL) = (department_approved_at IS NULL)
        AND (department_approval_note IS NULL
             OR (department_approved_at IS NOT NULL AND btrim(department_approval_note) <> ''))
        AND (status NOT IN ('DRAFT', 'SUBMITTED') OR department_approved_at IS NULL)
        AND (status NOT IN ('DEPARTMENT_APPROVED', 'APPROVED', 'ORDERED', 'RECEIVED', 'CLOSED')
             OR department_approved_at IS NOT NULL)),
    -- The final approval comes after the department's, names the quotation and keeps its amount.
    ADD CONSTRAINT ck_procurement_request_final_approval CHECK (
        (approved_by IS NULL) = (approved_at IS NULL)
        AND (approved_quotation_id IS NULL) = (approved_at IS NULL)
        AND (approved_amount IS NULL) = (approved_at IS NULL)
        AND (approved_amount IS NULL OR approved_amount > 0)
        AND (approval_note IS NULL OR (approved_at IS NOT NULL AND btrim(approval_note) <> ''))
        AND (approved_at IS NULL OR department_approved_at IS NOT NULL)
        AND (status NOT IN ('DRAFT', 'SUBMITTED', 'DEPARTMENT_APPROVED', 'REJECTED') OR approved_at IS NULL)
        AND (status NOT IN ('APPROVED', 'ORDERED', 'RECEIVED', 'CLOSED') OR approved_at IS NOT NULL)),
    -- Nobody decides a request they asked for themselves.
    ADD CONSTRAINT ck_procurement_request_not_own_decision CHECK (
        (department_approved_by IS NULL OR department_approved_by <> requested_by)
        AND (approved_by IS NULL OR approved_by <> requested_by)
        AND (rejected_by IS NULL OR rejected_by <> requested_by)),
    -- Exactly the rejected requests say who rejected them, when and why.
    ADD CONSTRAINT ck_procurement_request_rejection CHECK (
        (status = 'REJECTED') = (rejected_at IS NOT NULL)
        AND (rejected_by IS NULL) = (rejected_at IS NULL)
        AND (rejected_reason IS NULL) = (rejected_at IS NULL)
        AND (rejected_reason IS NULL OR btrim(rejected_reason) <> '')),
    -- Only an approved request is ordered, and an order says under which reference and when.
    ADD CONSTRAINT ck_procurement_request_order CHECK (
        (order_reference IS NULL) = (ordered_on IS NULL)
        AND (order_reference IS NULL OR (order_reference = btrim(order_reference) AND order_reference <> ''))
        AND (expected_on IS NULL OR (ordered_on IS NOT NULL AND expected_on >= ordered_on))
        AND (ordered_on IS NULL OR approved_at IS NOT NULL)
        AND (status NOT IN ('DRAFT', 'SUBMITTED', 'DEPARTMENT_APPROVED', 'APPROVED', 'REJECTED')
             OR ordered_on IS NULL)
        AND (status NOT IN ('ORDERED', 'RECEIVED', 'CLOSED') OR ordered_on IS NOT NULL)),
    -- Exactly what was received says on which day, and nothing arrives before it is ordered.
    ADD CONSTRAINT ck_procurement_request_receipt CHECK (
        (status IN ('RECEIVED', 'CLOSED')) = (received_on IS NOT NULL)
        AND (received_on IS NULL OR (ordered_on IS NOT NULL AND received_on >= ordered_on))
        AND (receipt_reference IS NULL
             OR (received_on IS NOT NULL AND receipt_reference = btrim(receipt_reference)
                 AND receipt_reference <> ''))),
    -- Exactly the closed requests say what there was to say at the end.
    ADD CONSTRAINT ck_procurement_request_closing CHECK (
        (status = 'CLOSED') = (closing_note IS NOT NULL)
        AND (closing_note IS NULL OR btrim(closing_note) <> ''));

-- The assets that came of a request, each from one of its lines. Written once, when the asset
-- is entered in the register, and never changed: what became of the asset afterwards is the
-- register's business.
CREATE TABLE procurement_asset (
    id             uuid        NOT NULL DEFAULT uuidv7(),
    institution_id uuid        NOT NULL,
    request_id     uuid        NOT NULL,
    item_id        uuid        NOT NULL,  -- the line it was bought under
    asset_id       uuid        NOT NULL,
    registered_by  uuid        NOT NULL,  -- a membership of this institution
    registered_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_procurement_asset PRIMARY KEY (id),
    CONSTRAINT fk_procurement_asset_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_procurement_asset_request FOREIGN KEY (institution_id, request_id)
        REFERENCES procurement_request (institution_id, id),
    -- Paired with the request: the line is one of that request's own.
    CONSTRAINT fk_procurement_asset_item FOREIGN KEY (institution_id, request_id, item_id)
        REFERENCES procurement_item (institution_id, request_id, id),
    CONSTRAINT fk_procurement_asset_asset FOREIGN KEY (institution_id, asset_id)
        REFERENCES asset (institution_id, id),
    CONSTRAINT fk_procurement_asset_registered_by FOREIGN KEY (institution_id, registered_by)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT uq_procurement_asset_institution_id UNIQUE (institution_id, id),
    -- An asset is bought once.
    CONSTRAINT uq_procurement_asset_asset UNIQUE (institution_id, asset_id)
);

CREATE INDEX ix_procurement_asset_request ON procurement_asset (institution_id, request_id, registered_at, id);

ALTER TABLE procurement_asset ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON procurement_asset TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT ON procurement_asset TO ${appRole};

ALTER TABLE procurement_activity
    DROP CONSTRAINT ck_procurement_activity_type,
    ADD CONSTRAINT ck_procurement_activity_type CHECK (activity_type IN (
        'RECORDED', 'DETAILS_CHANGED', 'STATUS_CHANGED',
        'QUOTATION_ADDED', 'QUOTATION_CHANGED', 'QUOTATION_WITHDRAWN',
        'QUOTATION_RECOMMENDED', 'RECOMMENDATION_REMOVED', 'FILE_ADDED', 'FILE_WITHDRAWN',
        'ASSET_REGISTERED'));

-- The case a request came from is also told when the request is approved, rejected, ordered
-- and received.
ALTER TABLE service_case_activity
    DROP CONSTRAINT ck_case_activity_type,
    ADD CONSTRAINT ck_case_activity_type CHECK (activity_type IN (
        'REPORTED', 'DETAILS_CHANGED', 'STATUS_CHANGED', 'ASSIGNED', 'NEXT_ACTION_CHANGED', 'COMMENT',
        'LETTER_LINKED', 'LETTER_UNLINKED', 'LETTER_SENT', 'LETTER_WITHDRAWN',
        'TRANSFER_LINKED', 'TRANSFER_UNLINKED', 'TRANSFER_DISPATCHED', 'TRANSFER_RECEIVED',
        'TRANSFER_CORRECTED', 'TRANSFER_CANCELLED', 'TRANSFER_WITHDRAWN',
        'INCIDENT_LINKED', 'INCIDENT_UNLINKED', 'INCIDENT_MITIGATED', 'INCIDENT_RESOLVED', 'INCIDENT_REOPENED',
        'INCIDENT_WITHDRAWN',
        'PROCUREMENT_SUBMITTED', 'PROCUREMENT_RETURNED', 'PROCUREMENT_CANCELLED',
        'PROCUREMENT_APPROVED', 'PROCUREMENT_REJECTED', 'PROCUREMENT_ORDERED', 'PROCUREMENT_RECEIVED'));
