-- Creates the two database roles CivicDesk uses. PostgreSQL runs this once, when the data
-- directory is first initialised, as the superuser and connected to the CivicDesk database.
-- The integration tests load this same file, so tests and local development cannot drift.
--
--   civicdesk_owner  owns the schema and runs migrations (Flyway). Never used by the application.
--   civicdesk_app    the application's own login. It cannot change the schema, and because it
--                    is neither a superuser nor a table owner, row-level security applies to it.
--
-- Passwords come from the container's environment. If either variable is missing, the
-- CREATE ROLE statement below fails and initialisation stops, rather than creating a role
-- with a blank or default password.

\getenv owner_password CIVICDESK_DB_OWNER_PASSWORD
\getenv app_password CIVICDESK_DB_APP_PASSWORD

CREATE ROLE civicdesk_owner LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS PASSWORD :'owner_password';
CREATE ROLE civicdesk_app   LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS PASSWORD :'app_password';

ALTER DATABASE :"DBNAME" OWNER TO civicdesk_owner;
ALTER SCHEMA public OWNER TO civicdesk_owner;

-- Start from nothing and grant only what is needed. Table privileges are granted
-- explicitly by each migration, so a new table is closed to the application by default.
REVOKE ALL ON DATABASE :"DBNAME" FROM PUBLIC;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT CONNECT ON DATABASE :"DBNAME" TO civicdesk_app;
GRANT USAGE ON SCHEMA public TO civicdesk_app;
