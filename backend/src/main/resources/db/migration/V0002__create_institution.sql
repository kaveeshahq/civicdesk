-- The institution registry. These tables belong to the platform, not to any one institution:
-- they are what a Platform Administrator manages.

CREATE TABLE institution (
    id               uuid         NOT NULL DEFAULT uuidv7(),
    code             varchar(20)  NOT NULL,
    name             varchar(200) NOT NULL,   -- English working name
    name_si          varchar(200),            -- Sinhala name
    name_ta          varchar(200),            -- Tamil name
    institution_type varchar(30)  NOT NULL,
    status           varchar(20)  NOT NULL DEFAULT 'PENDING',
    contact_email    varchar(254),
    contact_phone    varchar(30),
    address          varchar(500),
    version          bigint       NOT NULL DEFAULT 0,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    created_by       uuid         NOT NULL,
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    updated_by       uuid         NOT NULL,
    CONSTRAINT pk_institution PRIMARY KEY (id),
    -- The all-zero id is what the application uses to mean "no institution". No real
    -- institution may ever have it, or "no institution" would match that institution's data.
    CONSTRAINT ck_institution_id_not_nil CHECK (id <> '00000000-0000-0000-0000-000000000000'),
    CONSTRAINT uq_institution_code UNIQUE (code),
    -- Uppercase letters and digits in hyphen-separated groups, starting with a letter:
    -- BOR, MOH, DS-POLONNARUWA. Stored in this one form, so a plain unique constraint is enough.
    CONSTRAINT ck_institution_code CHECK (code ~ '^[A-Z][A-Z0-9]*(-[A-Z0-9]+)*$'
                                          AND char_length(code) BETWEEN 2 AND 20),
    CONSTRAINT ck_institution_name CHECK (name = btrim(name) AND name <> ''),
    CONSTRAINT ck_institution_type CHECK (institution_type IN
        ('MINISTRY', 'DEPARTMENT', 'STATUTORY_BODY', 'DISTRICT_SECRETARIAT', 'HOSPITAL', 'EDUCATION', 'OTHER')),
    CONSTRAINT ck_institution_status CHECK (status IN ('PENDING', 'ACTIVE', 'SUSPENDED', 'DEACTIVATED')),
    CONSTRAINT fk_institution_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_institution_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id)
);

-- One row per status change, never updated or removed. The application enforces which
-- changes are allowed; the checks below are a second line of defence that also covers
-- changes made by hand.
CREATE TABLE institution_status_change (
    id             uuid        NOT NULL DEFAULT uuidv7(),
    institution_id uuid        NOT NULL,
    from_status    varchar(20) NOT NULL,
    to_status      varchar(20) NOT NULL,
    reason         varchar(500),
    changed_at     timestamptz NOT NULL DEFAULT now(),
    changed_by     uuid        NOT NULL,
    CONSTRAINT pk_institution_status_change PRIMARY KEY (id),
    CONSTRAINT fk_isc_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_isc_changed_by FOREIGN KEY (changed_by) REFERENCES user_account (id),
    CONSTRAINT ck_isc_transition CHECK ((from_status, to_status) IN (
        ('PENDING', 'ACTIVE'),
        ('PENDING', 'DEACTIVATED'),
        ('ACTIVE', 'SUSPENDED'),
        ('ACTIVE', 'DEACTIVATED'),
        ('SUSPENDED', 'ACTIVE'),
        ('SUSPENDED', 'DEACTIVATED'))),
    -- Suspending or deactivating must be explained.
    CONSTRAINT ck_isc_reason CHECK (to_status NOT IN ('SUSPENDED', 'DEACTIVATED')
                                    OR btrim(coalesce(reason, '')) <> '')
);

CREATE INDEX ix_isc_institution ON institution_status_change (institution_id, changed_at);

-- Institutions can be read, added and changed, never deleted.
GRANT SELECT, INSERT, UPDATE ON institution TO ${appRole};
-- History can be read and added to, never changed.
GRANT SELECT, INSERT ON institution_status_change TO ${appRole};
