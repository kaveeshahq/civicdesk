-- A transfer is followed on its way: dispatched, then received. One asked for but no longer
-- needed is cancelled; one entered by mistake is withdrawn. A transfer can belong to a case.

ALTER TABLE equipment_transfer
    ADD COLUMN dispatched_on  date,           -- the day the item left
    ADD COLUMN handed_over_by varchar(200),   -- who gave it out, by name
    ADD COLUMN carried_by     varchar(200),   -- who or what carries it: a driver, a vehicle, a courier
    ADD COLUMN dispatch_note  varchar(1000),  -- such as the condition it left in
    ADD COLUMN received_on    date,           -- the day it arrived
    ADD COLUMN received_by    varchar(200),   -- who took it in, by name
    ADD COLUMN receipt_note   varchar(1000),  -- such as the condition it arrived in
    ADD COLUMN closed_reason  varchar(500),   -- why it was cancelled or withdrawn
    -- The case the transfer belongs to, if any. A transfer belongs to at most one case.
    ADD COLUMN case_id        uuid,
    ADD CONSTRAINT fk_equipment_transfer_case FOREIGN KEY (institution_id, case_id)
        REFERENCES service_case (institution_id, id),
    DROP CONSTRAINT ck_equipment_transfer_status,
    ADD CONSTRAINT ck_equipment_transfer_status
        CHECK (status IN ('REQUESTED', 'DISPATCHED', 'RECEIVED', 'CANCELLED', 'WITHDRAWN')),
    -- A transfer that is on its way or has arrived says when it left and who handed it over.
    -- One that never left says nothing about leaving. A withdrawn one keeps whatever it said.
    ADD CONSTRAINT ck_equipment_transfer_dispatch CHECK (
        (status NOT IN ('DISPATCHED', 'RECEIVED') OR dispatched_on IS NOT NULL)
        AND (status NOT IN ('REQUESTED', 'CANCELLED') OR dispatched_on IS NULL)
        AND ((dispatched_on IS NULL) = (handed_over_by IS NULL))
        AND (dispatched_on IS NOT NULL OR (carried_by IS NULL AND dispatch_note IS NULL))
        AND (handed_over_by IS NULL OR (handed_over_by = btrim(handed_over_by) AND handed_over_by <> ''))),
    -- Only an item that left can arrive, and not before it left. A transfer that has arrived
    -- says when and who took it in.
    ADD CONSTRAINT ck_equipment_transfer_receipt CHECK (
        (status <> 'RECEIVED' OR received_on IS NOT NULL)
        AND (status NOT IN ('REQUESTED', 'DISPATCHED', 'CANCELLED') OR received_on IS NULL)
        AND ((received_on IS NULL) = (received_by IS NULL))
        AND (received_on IS NOT NULL OR receipt_note IS NULL)
        AND (received_on IS NULL OR (dispatched_on IS NOT NULL AND received_on >= dispatched_on))
        AND (received_by IS NULL OR (received_by = btrim(received_by) AND received_by <> ''))),
    -- Exactly the cancelled and withdrawn transfers say why.
    ADD CONSTRAINT ck_equipment_transfer_closed_reason CHECK (
        (status IN ('CANCELLED', 'WITHDRAWN')) = (closed_reason IS NOT NULL)
        AND (closed_reason IS NULL OR btrim(closed_reason) <> ''));

CREATE INDEX ix_equipment_transfer_case ON equipment_transfer (institution_id, case_id) WHERE case_id IS NOT NULL;

ALTER TABLE equipment_transfer_activity
    DROP CONSTRAINT ck_equipment_transfer_activity_type,
    ADD CONSTRAINT ck_equipment_transfer_activity_type CHECK (activity_type IN (
        'REQUESTED', 'DETAILS_CHANGED', 'DISPATCHED', 'RECEIVED', 'CANCELLED', 'WITHDRAWN',
        'CASE_LINKED', 'CASE_UNLINKED'));

-- A case's timeline also says what happened to its transfers. As with letters, the entry
-- describes the transfer in words and holds no reference to it, so cases do not depend on
-- transfers.
ALTER TABLE service_case_activity
    DROP CONSTRAINT ck_case_activity_type,
    ADD CONSTRAINT ck_case_activity_type CHECK (activity_type IN (
        'REPORTED', 'DETAILS_CHANGED', 'STATUS_CHANGED', 'ASSIGNED', 'NEXT_ACTION_CHANGED', 'COMMENT',
        'LETTER_LINKED', 'LETTER_UNLINKED', 'LETTER_SENT', 'LETTER_WITHDRAWN',
        'TRANSFER_LINKED', 'TRANSFER_UNLINKED', 'TRANSFER_DISPATCHED', 'TRANSFER_RECEIVED',
        'TRANSFER_CORRECTED', 'TRANSFER_CANCELLED', 'TRANSFER_WITHDRAWN'));
