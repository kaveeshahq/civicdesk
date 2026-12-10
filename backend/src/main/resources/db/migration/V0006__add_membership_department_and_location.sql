-- A member may be placed in one department and at one location of their institution. Both
-- are optional.
--
-- Each foreign key uses two columns, the institution and the department (or location), so
-- that a member can only ever be placed in a department or location of their own
-- institution. When department_id or location_id is NULL the key is not checked.

ALTER TABLE institution_membership
    ADD COLUMN department_id uuid,
    ADD COLUMN location_id   uuid,
    ADD CONSTRAINT fk_membership_department FOREIGN KEY (institution_id, department_id)
        REFERENCES department (institution_id, id),
    ADD CONSTRAINT fk_membership_location FOREIGN KEY (institution_id, location_id)
        REFERENCES location (institution_id, id);

CREATE INDEX ix_membership_department ON institution_membership (institution_id, department_id)
    WHERE department_id IS NOT NULL;

CREATE INDEX ix_membership_location ON institution_membership (institution_id, location_id)
    WHERE location_id IS NOT NULL;
