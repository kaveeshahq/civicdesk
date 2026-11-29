-- Foundation for keeping each institution's data separate inside the database itself.
--
-- At the start of every transaction made on behalf of an institution, the application
-- records that institution's id in the setting "app.institution_id". The setting lasts only
-- for that transaction. Row-level security policies on institution-owned tables compare each
-- row against it through the function below.
--
-- When the setting is absent or empty the function returns NULL. No row's institution_id
-- equals NULL, so a transaction with no institution sees, and can write, no
-- institution-owned rows at all.
--
-- Every institution-owned table created from now on must follow this pattern:
--
--     institution_id uuid NOT NULL REFERENCES institution (id),
--     CONSTRAINT uq_<table>_institution_id UNIQUE (institution_id, id),
--     -- references to other institution-owned tables use (institution_id, <other>_id)
--
--     ALTER TABLE <table> ENABLE ROW LEVEL SECURITY;
--     CREATE POLICY institution_isolation ON <table> TO ${appRole}
--         USING      (institution_id = (SELECT current_institution_id()))
--         WITH CHECK (institution_id = (SELECT current_institution_id()));
--     GRANT SELECT, INSERT, UPDATE ON <table> TO ${appRole};
--
-- An automated test fails the build if a table with an institution_id column skips this.

CREATE FUNCTION current_institution_id() RETURNS uuid
    LANGUAGE sql
    STABLE
AS $$
    SELECT NULLIF(current_setting('app.institution_id', true), '')::uuid
$$;

REVOKE ALL ON FUNCTION current_institution_id() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION current_institution_id() TO ${appRole};
