-- The part of identity that does not depend on any institution: a sign-in account, and the
-- record that an account is a Platform Administrator. Memberships, roles and permissions
-- arrive later, with the institutions they belong to.

CREATE TABLE user_account (
    id            uuid         NOT NULL DEFAULT uuidv7(),
    email         varchar(254) NOT NULL,
    display_name  varchar(150) NOT NULL,
    -- NULL means the account cannot sign in with a password (invited, or external sign-in later).
    password_hash varchar(255),
    enabled       boolean      NOT NULL DEFAULT true,
    version       bigint       NOT NULL DEFAULT 0,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    -- NULL only for the first account, which is created by the system at startup.
    created_by    uuid,
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    updated_by    uuid,
    CONSTRAINT pk_user_account PRIMARY KEY (id),
    CONSTRAINT uq_user_account_email UNIQUE (email),
    -- Stored in one canonical form, so a plain unique constraint is enough.
    CONSTRAINT ck_user_account_email CHECK (email = lower(btrim(email)) AND email <> ''),
    CONSTRAINT ck_user_account_display_name CHECK (display_name = btrim(display_name) AND display_name <> ''),
    CONSTRAINT fk_user_account_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_user_account_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id)
);

-- Platform administration is a separate grant, not a flag on the account, so that nothing
-- which edits accounts can hand it out by accident. A grant is never deleted: revoking it
-- fills in the revocation columns, and granting again adds a new row.
CREATE TABLE platform_admin (
    id         uuid        NOT NULL DEFAULT uuidv7(),
    user_id    uuid        NOT NULL,
    granted_at timestamptz NOT NULL DEFAULT now(),
    -- NULL only for the first grant, which is made by the system at startup.
    granted_by uuid,
    revoked_at timestamptz,
    revoked_by uuid,
    CONSTRAINT pk_platform_admin PRIMARY KEY (id),
    CONSTRAINT fk_platform_admin_user FOREIGN KEY (user_id) REFERENCES user_account (id),
    CONSTRAINT fk_platform_admin_granted_by FOREIGN KEY (granted_by) REFERENCES user_account (id),
    CONSTRAINT fk_platform_admin_revoked_by FOREIGN KEY (revoked_by) REFERENCES user_account (id),
    CONSTRAINT ck_platform_admin_revocation CHECK ((revoked_at IS NULL) = (revoked_by IS NULL))
);

-- At most one active grant per account.
CREATE UNIQUE INDEX uq_platform_admin_active ON platform_admin (user_id) WHERE revoked_at IS NULL;

-- The application may read, add and change these rows. It is never granted DELETE.
GRANT SELECT, INSERT, UPDATE ON user_account TO ${appRole};
GRANT SELECT, INSERT, UPDATE ON platform_admin TO ${appRole};
