# Database schema

PostgreSQL 18. The schema is created only by Flyway migrations in
`backend/src/main/resources/db/migration`. This page describes what exists after Phase 2.

## Tables

```mermaid
erDiagram
    user_account ||--o{ platform_admin : "is granted"
    user_account ||--o{ institution : "created / updated by"
    institution  ||--o{ institution_status_change : "has history"
    user_account ||--o{ institution_status_change : "changed by"

    user_account {
        uuid id PK
        varchar email UK "lower case, trimmed"
        varchar display_name
        varchar password_hash "bcrypt; null = cannot sign in with a password"
        boolean enabled
        bigint version
        timestamptz created_at
        uuid created_by FK "null only for the first account"
        timestamptz updated_at
        uuid updated_by FK
    }

    platform_admin {
        uuid id PK
        uuid user_id FK
        timestamptz granted_at
        uuid granted_by FK "null only for the first grant"
        timestamptz revoked_at "null = active"
        uuid revoked_by FK
    }

    institution {
        uuid id PK
        varchar code UK "BOR, DS-POLONNARUWA"
        varchar name "English"
        varchar name_si "Sinhala, optional"
        varchar name_ta "Tamil, optional"
        varchar institution_type
        varchar status "PENDING, ACTIVE, SUSPENDED, DEACTIVATED"
        varchar contact_email
        varchar contact_phone
        varchar address
        bigint version
        timestamptz created_at
        uuid created_by FK
        timestamptz updated_at
        uuid updated_by FK
    }

    institution_status_change {
        uuid id PK
        uuid institution_id FK
        varchar from_status
        varchar to_status
        varchar reason "required for SUSPENDED and DEACTIVATED"
        timestamptz changed_at
        uuid changed_by FK
    }
```

All four tables belong to the platform, not to any one institution. They are what a Platform
Administrator manages.

## Rules the database enforces itself

These hold even for changes made by hand, outside the application.

| Rule | Where |
|---|---|
| Institution code is 2–20 characters, uppercase letters and digits in hyphen-separated groups, starting with a letter, and unique | `ck_institution_code`, `uq_institution_code` |
| Status and type are from the fixed lists | `ck_institution_status`, `ck_institution_type` |
| Only the six allowed status changes can be recorded | `ck_isc_transition` |
| Suspending or deactivating needs a reason | `ck_isc_reason` |
| An institution always names who created and last changed it | `created_by`, `updated_by` are `NOT NULL` |
| No institution can have the all-zero id, which the application uses to mean "no institution" | `ck_institution_id_not_nil` |
| An account has at most one active platform-administrator grant | `uq_platform_admin_active` |
| Emails are stored trimmed and in lower case | `ck_user_account_email` |

The same lifecycle and code rules are also written in Java. `InstitutionSchemaIT` fails the
build if the Java rules and the database constraints ever disagree.

## Database accounts

| Account | Used by | May |
|---|---|---|
| `civicdesk_owner` | Flyway migrations only | Create and change tables |
| `civicdesk_app` | The running application | Read, insert and update rows where a migration granted it |

`civicdesk_app` is never granted `DELETE` or `TRUNCATE`, cannot create tables, and can only
insert into and read `institution_status_change`, so history cannot be rewritten. The
application refuses to start if it is connected as a superuser, as a role that bypasses
row-level security, or as a role that owns tables.

## Institution-owned tables (from Phase 3)

Departments, locations, cases, assets and letters will each belong to one institution. Every
such table must follow this pattern, defined in migration `V0003`:

```sql
CREATE TABLE department (
    id             uuid NOT NULL DEFAULT uuidv7(),
    institution_id uuid NOT NULL REFERENCES institution (id),
    -- ... columns ...
    CONSTRAINT pk_department PRIMARY KEY (id),
    CONSTRAINT uq_department_institution_id UNIQUE (institution_id, id)
    -- a reference to another institution-owned table uses both columns:
    -- FOREIGN KEY (institution_id, parent_id) REFERENCES department (institution_id, id)
);

ALTER TABLE department ENABLE ROW LEVEL SECURITY;
CREATE POLICY institution_isolation ON department TO civicdesk_app
    USING      (institution_id = (SELECT current_institution_id()))
    WITH CHECK (institution_id = (SELECT current_institution_id()));
GRANT SELECT, INSERT, UPDATE ON department TO civicdesk_app;
```

and its Java entity must extend `InstitutionScopedEntity`. Together these give two
independent layers:

1. **Hibernate** adds the current institution to every query and stamps it on every new row.
2. **PostgreSQL row-level security** refuses other institutions' rows even for SQL that does
   not go through Hibernate.

With no institution chosen, both layers return no rows. That is what a Platform Administrator
gets: they manage the registry above and see nothing inside any institution.

`InstitutionTableConventionIT` inspects the database and fails the build if any table with an
`institution_id` column is missing a required column, row-level security, a policy, or the
`(institution_id, id)` key. `InstitutionIsolationIT` proves both layers work, each on its own,
against a test-only table built to this pattern.

### What this does and does not protect against

It protects against application mistakes: a forgotten filter, a hand-written query, a bug in
a new feature. It does not protect against someone who can run arbitrary SQL as
`civicdesk_app`, because that account is trusted to say which institution it is working for.
Protecting the application's own credentials remains essential.
