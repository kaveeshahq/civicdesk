-- The internal structure of an institution: its departments, and the places it operates
-- from (for the Bureau of Rehabilitation: Head Office, district offices and the centres such
-- as Polonnaruwa). Both are institution-owned and follow the pattern set out in V0003.
--
-- Neither is ever deleted. A department or location that is no longer used is marked
-- inactive, so that records which refer to it keep making sense.

CREATE TABLE department (
    id             uuid         NOT NULL DEFAULT uuidv7(),
    institution_id uuid         NOT NULL,
    code           varchar(20)  NOT NULL,
    name           varchar(200) NOT NULL,   -- English working name
    name_si        varchar(200),            -- Sinhala name
    name_ta        varchar(200),            -- Tamil name
    active         boolean      NOT NULL DEFAULT true,
    version        bigint       NOT NULL DEFAULT 0,
    created_at     timestamptz  NOT NULL DEFAULT now(),
    created_by     uuid         NOT NULL,
    updated_at     timestamptz  NOT NULL DEFAULT now(),
    updated_by     uuid         NOT NULL,
    CONSTRAINT pk_department PRIMARY KEY (id),
    CONSTRAINT fk_department_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_department_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_department_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_department_institution_id UNIQUE (institution_id, id),
    -- A code is unique within its institution; two institutions may both have an "IT".
    CONSTRAINT uq_department_code UNIQUE (institution_id, code),
    CONSTRAINT ck_department_code CHECK (code ~ '^[A-Z][A-Z0-9]*(-[A-Z0-9]+)*$'
                                         AND char_length(code) BETWEEN 2 AND 20),
    CONSTRAINT ck_department_name CHECK (name = btrim(name) AND name <> '')
);

ALTER TABLE department ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON department TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON department TO ${appRole};

CREATE TABLE location (
    id             uuid         NOT NULL DEFAULT uuidv7(),
    institution_id uuid         NOT NULL,
    code           varchar(20)  NOT NULL,
    name           varchar(200) NOT NULL,
    name_si        varchar(200),
    name_ta        varchar(200),
    location_type  varchar(30)  NOT NULL,
    address        varchar(500),
    district       varchar(100),
    contact_phone  varchar(30),
    active         boolean      NOT NULL DEFAULT true,
    version        bigint       NOT NULL DEFAULT 0,
    created_at     timestamptz  NOT NULL DEFAULT now(),
    created_by     uuid         NOT NULL,
    updated_at     timestamptz  NOT NULL DEFAULT now(),
    updated_by     uuid         NOT NULL,
    CONSTRAINT pk_location PRIMARY KEY (id),
    CONSTRAINT fk_location_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT fk_location_created_by FOREIGN KEY (created_by) REFERENCES user_account (id),
    CONSTRAINT fk_location_updated_by FOREIGN KEY (updated_by) REFERENCES user_account (id),
    CONSTRAINT uq_location_institution_id UNIQUE (institution_id, id),
    CONSTRAINT uq_location_code UNIQUE (institution_id, code),
    CONSTRAINT ck_location_code CHECK (code ~ '^[A-Z][A-Z0-9]*(-[A-Z0-9]+)*$'
                                       AND char_length(code) BETWEEN 2 AND 20),
    CONSTRAINT ck_location_name CHECK (name = btrim(name) AND name <> ''),
    CONSTRAINT ck_location_type CHECK (location_type IN ('HEAD_OFFICE', 'DISTRICT_OFFICE', 'CENTRE', 'OTHER'))
);

ALTER TABLE location ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON location TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON location TO ${appRole};
