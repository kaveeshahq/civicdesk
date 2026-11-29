-- Exists only in tests. It is the simplest possible institution-owned table, built exactly
-- to the pattern in V0003, so that institution isolation can be proven before any real
-- institution-owned table exists. Real tables in later phases must look like this one.

DROP TABLE IF EXISTS institution_probe;

CREATE TABLE institution_probe (
    id             uuid         NOT NULL DEFAULT uuidv7(),
    institution_id uuid         NOT NULL,
    label          varchar(100) NOT NULL,
    version        bigint       NOT NULL DEFAULT 0,
    created_at     timestamptz  NOT NULL DEFAULT now(),
    created_by     uuid,
    updated_at     timestamptz  NOT NULL DEFAULT now(),
    updated_by     uuid,
    CONSTRAINT pk_institution_probe PRIMARY KEY (id),
    CONSTRAINT fk_institution_probe_institution FOREIGN KEY (institution_id) REFERENCES institution (id),
    CONSTRAINT uq_institution_probe_institution_id UNIQUE (institution_id, id)
);

ALTER TABLE institution_probe ENABLE ROW LEVEL SECURITY;

CREATE POLICY institution_isolation ON institution_probe TO ${appRole}
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));

GRANT SELECT, INSERT, UPDATE ON institution_probe TO ${appRole};
