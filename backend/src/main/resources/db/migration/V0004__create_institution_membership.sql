-- Who belongs to which institution, and in what role. These are the first tables that are
-- owned by an institution, so they follow the pattern set out in V0003.

-- The signed-in user's id, recorded by the application at the start of each transaction in
-- the setting "app.user_id". NULL when nobody is signed in.
CREATE FUNCTION current_user_id() RETURNS uuid
    LANGUAGE sql
    STABLE
AS $$
    SELECT NULLIF(current_setting('app.user_id', true), '')::uuid
$$;

REVOKE ALL ON FUNCTION current_user_id() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION current_user_id() TO ${appRole};

-- One row per person per institution. A person is invited first; the row becomes ACTIVE
-- when they accept. Rows are never deleted: a member who leaves becomes REMOVED, and the
-- same row is reused if they are invited again.
CREATE TABLE institution_membership (
    id                    uuid        NOT NULL DEFAULT uuidv7(),
    institution_id        uuid        NOT NULL,
    user_id               uuid        NOT NULL,
    status                varchar(20) NOT NULL,
    -- Only a hash of the invitation link's secret is stored, so reading this table does not
    -- let anyone accept an invitation.
    invitation_token_hash varchar(64),
    invitation_expires_at timestamptz,
    accepted_at           timestamptz,
    version               bigint      NOT NULL DEFAULT 0,
    created_at            timestamptz NOT NULL DEFAULT now(),
    created_by            uuid        NOT NULL,
    updated_at            timestamptz NOT NULL DEFAULT now(),
    updated_by            uuid        NOT NULL,
    CONSTRAINT pk_institution_membership PRIMARY KEY (id),
    CONSTRAINT fk_membership_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_membership_user FOREIGN KEY (user_id) REFERENCES user_account (id),
    CONSTRAINT fk_membership_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_membership_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_institution_membership_institution_id UNIQUE (institution_id, id),
    CONSTRAINT uq_institution_membership_user UNIQUE (institution_id, user_id),
    CONSTRAINT ck_membership_status CHECK (status IN ('INVITED', 'ACTIVE', 'SUSPENDED', 'REMOVED')),
    -- An invitation link exists exactly while the person is invited, and always has an expiry.
    CONSTRAINT ck_membership_invitation CHECK ((status = 'INVITED') = (invitation_token_hash IS NOT NULL)),
    CONSTRAINT ck_membership_invitation_expiry
        CHECK ((invitation_token_hash IS NULL) = (invitation_expires_at IS NULL))
);

CREATE INDEX ix_membership_user ON institution_membership (user_id);

ALTER TABLE institution_membership ENABLE ROW LEVEL SECURITY;

-- Within an institution: see and change that institution's memberships only.
CREATE POLICY institution_isolation ON institution_membership TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

-- A person may also read their own memberships, in any institution, so that after signing
-- in they can be shown which institutions they belong to. Read only: this policy never
-- allows a change.
CREATE POLICY own_memberships ON institution_membership FOR SELECT TO ${appRole}
    USING (user_id = (SELECT current_user_id()));

GRANT SELECT, INSERT, UPDATE ON institution_membership TO ${appRole};

-- The roles a member holds. A role is never deleted from this table: taking a role away
-- fills in the revocation columns, so who held which role, and when, stays on record.
CREATE TABLE institution_membership_role (
    id             uuid        NOT NULL DEFAULT uuidv7(),
    institution_id uuid        NOT NULL,
    membership_id  uuid        NOT NULL,
    role_code      varchar(40) NOT NULL,
    revoked_at     timestamptz,
    revoked_by     uuid,
    version        bigint      NOT NULL DEFAULT 0,
    created_at     timestamptz NOT NULL DEFAULT now(),
    created_by     uuid        NOT NULL,
    updated_at     timestamptz NOT NULL DEFAULT now(),
    updated_by     uuid        NOT NULL,
    CONSTRAINT pk_institution_membership_role PRIMARY KEY (id),
    CONSTRAINT fk_membership_role_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    -- Both columns, so a role can only be attached to a membership of the same institution.
    CONSTRAINT fk_membership_role_membership FOREIGN KEY (institution_id, membership_id)
        REFERENCES institution_membership (institution_id, id),
    CONSTRAINT fk_membership_role_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_membership_role_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT fk_membership_role_revoked_by FOREIGN KEY (revoked_by) REFERENCES user_account (id),
    CONSTRAINT uq_institution_membership_role_institution_id UNIQUE (institution_id, id),
    -- The built-in roles. This check is relaxed when institutions can define their own.
    CONSTRAINT ck_membership_role_code
        CHECK (role_code IN ('INSTITUTION_ADMIN', 'IT_OFFICER', 'DEPARTMENT_MANAGER', 'STAFF')),
    CONSTRAINT ck_membership_role_revocation CHECK ((revoked_at IS NULL) = (revoked_by IS NULL))
);

-- A member holds each role at most once at a time.
CREATE UNIQUE INDEX uq_membership_role_active ON institution_membership_role (membership_id, role_code)
    WHERE revoked_at IS NULL;

ALTER TABLE institution_membership_role ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON institution_membership_role TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON institution_membership_role TO ${appRole};
