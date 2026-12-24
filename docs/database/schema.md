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

These four tables belong to the platform, not to any one institution. They are what a Platform
Administrator manages.

## Membership tables (institution-owned)

Added in Phase 3B. These are the first tables owned by an institution, so they are protected
by row-level security as described further down.

```mermaid
erDiagram
    institution  ||--o{ institution_membership : "has members"
    user_account ||--o{ institution_membership : "belongs through"
    institution_membership ||--o{ institution_membership_role : "holds"

    institution_membership {
        uuid id PK
        uuid institution_id FK
        uuid user_id FK
        varchar status "INVITED, ACTIVE, SUSPENDED, REMOVED"
        varchar invitation_token_hash "SHA-256 of the link's secret; set only while INVITED"
        timestamptz invitation_expires_at
        timestamptz accepted_at
        uuid department_id FK "optional; with institution_id, so it must be the same institution"
        uuid location_id FK "optional; with institution_id, so it must be the same institution"
        bigint version
        timestamptz created_at
        uuid created_by FK
        timestamptz updated_at
        uuid updated_by FK
    }

    institution_membership_role {
        uuid id PK
        uuid institution_id FK
        uuid membership_id FK "with institution_id, so it must be the same institution"
        varchar role_code "INSTITUTION_ADMIN, IT_OFFICER, ASSET_MANAGER, DEPARTMENT_MANAGER, STAFF"
        timestamptz revoked_at "null = currently held"
        uuid revoked_by FK
        bigint version
        timestamptz created_at
        uuid created_by FK
    }
```

- A person has one membership row per institution (`UNIQUE (institution_id, user_id)`). It is
  never deleted: someone who leaves becomes `REMOVED`, and the row is reused if they return.
- Roles are never deleted either. Taking a role away fills in `revoked_at` and `revoked_by`, so
  who held which role, and when, stays on record. A member holds each role at most once at a
  time (`uq_membership_role_active`).
- The invitation link's secret is not stored, only its hash. Reading the database is not
  enough to accept an invitation.
- What each role permits is defined in code (`InstitutionRole`), not in the database.
- A member may be placed in one department and at one location (added in Phase 3D). The
  foreign keys pair each with `institution_id`, so the database itself refuses to place a
  member in another institution's department or location.

Besides the usual institution policy, `institution_membership` has one more, read-only policy:
a signed-in person may read **their own** membership rows in any institution. That is what
lets the application show someone which institutions they belong to before they have chosen
one. It never allows a change, and it does not extend to roles.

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

## Department and location tables (institution-owned)

Added in Phase 3C. They describe an institution's internal structure and are managed by its
own administrators.

```mermaid
erDiagram
    institution ||--o{ department : "has"
    institution ||--o{ location : "operates from"

    department {
        uuid id PK
        uuid institution_id FK
        varchar code "unique within the institution: IT, FINANCE"
        varchar name "English"
        varchar name_si "Sinhala, optional"
        varchar name_ta "Tamil, optional"
        boolean active
        bigint version
        timestamptz created_at
        uuid created_by FK
        timestamptz updated_at
        uuid updated_by FK
    }

    location {
        uuid id PK
        uuid institution_id FK
        varchar code "unique within the institution: HQ, CENTRE-POLONNARUWA"
        varchar name "English"
        varchar name_si "Sinhala, optional"
        varchar name_ta "Tamil, optional"
        varchar location_type "HEAD_OFFICE, DISTRICT_OFFICE, CENTRE, OTHER"
        varchar address
        varchar district
        varchar contact_phone
        boolean active
        bigint version
        timestamptz created_at
        uuid created_by FK
        timestamptz updated_at
        uuid updated_by FK
    }
```

- A code is unique within its institution only: two institutions can each have an `IT`
  department. The code follows the same shape as an institution code.
- Neither is ever deleted. One that is no longer used is marked inactive, so that records
  which refer to it later (members, cases, assets) keep making sense.

## Case tables (institution-owned)

Added in Phase 4A.

```mermaid
erDiagram
    institution ||--o{ service_case : "has"
    institution_membership ||--o{ service_case : "reported by / assigned to"
    department ||--o{ service_case : "filed under"
    location ||--o{ service_case : "at"
    service_case ||--o{ service_case_activity : "history"

    service_case {
        uuid id PK
        uuid institution_id FK
        varchar case_number "IT-2026-0042, unique within the institution"
        varchar case_type "SERVICE_REQUEST, EQUIPMENT_REPAIR"
        varchar category
        varchar priority "LOW, NORMAL, HIGH, URGENT"
        varchar status
        varchar title
        varchar description
        varchar equipment_description "in words; copied from the asset when one is named"
        varchar equipment_identifier "serial or inventory number"
        uuid asset_id FK "the asset it is about, optional (V0017)"
        uuid reported_by FK "a membership"
        uuid assigned_to FK "a membership, optional"
        uuid department_id FK
        uuid location_id FK
        varchar next_action
        varchar resolution "required to close"
        timestamptz closed_at
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }

    service_case_activity {
        uuid id PK
        uuid institution_id FK
        uuid case_id FK
        varchar activity_type "REPORTED, DETAILS_CHANGED, STATUS_CHANGED, ASSIGNED, NEXT_ACTION_CHANGED, COMMENT, LETTER_LINKED, LETTER_UNLINKED, LETTER_SENT, LETTER_WITHDRAWN, TRANSFER_LINKED, TRANSFER_UNLINKED, TRANSFER_DISPATCHED, TRANSFER_RECEIVED, TRANSFER_CORRECTED, TRANSFER_CANCELLED, TRANSFER_WITHDRAWN"
        uuid actor FK "the membership of whoever did it"
        timestamptz occurred_at
        varchar from_status
        varchar to_status
        uuid from_assignee FK
        uuid to_assignee FK
        varchar note
    }

    service_case_number {
        uuid institution_id PK
        integer year PK
        integer last_number
    }
```

- People on a case are referred to by their **membership**, and every reference to a member,
  department or location is paired with `institution_id`. A case can therefore only ever
  point at people and places of its own institution.
- `service_case_activity` is the case's history and timeline. The application may only read
  it and add to it, never change or delete.
- `service_case_number` holds the last number handed out per institution and year. A new case
  takes the next one inside its own transaction, which locks that row until the transaction
  ends: no two cases share a number, and a report that fails gives its number back.
- A closed case must have a resolution, and only a closed case has a closing time
  (`ck_service_case_resolution`, `ck_service_case_closed_at`).
- A comment must say something (`ck_case_activity_comment`). A case's next action is either
  absent or real text, and a closed or cancelled case has none
  (`ck_service_case_next_action`, `ck_service_case_next_action_finished`). These three were
  added in `V0008`.

## Correspondence tables (institution-owned)

Added in Phase 5 (`V0009` to `V0011`).

```mermaid
erDiagram
    institution ||--o{ letter : "has"
    institution_membership ||--o{ letter : "recorded by"
    letter ||--o{ letter_activity : "history"
    letter ||--o{ letter_case_link : "concerns"
    service_case ||--o{ letter_case_link : "has letters"
    letter ||--o{ letter_file : "scanned copies"

    letter {
        uuid id PK
        uuid institution_id FK
        varchar register_number "IN-2026-0007, unique per institution"
        varchar direction "INCOMING, OUTGOING"
        varchar status "RECEIVED, PREPARED, SENT, WITHDRAWN"
        varchar reference_number "the official reference on the letter"
        varchar subject
        date letter_date
        varchar correspondent "from (incoming) or to (outgoing)"
        date received_on
        date sent_on
        varchar delivery_method
        varchar summary
        varchar withdrawn_reason
        uuid recorded_by FK "a membership"
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }

    letter_activity {
        uuid id PK
        uuid institution_id FK
        uuid letter_id FK
        varchar activity_type "RECORDED, DETAILS_CHANGED, SENT, WITHDRAWN, CASE_LINKED, CASE_UNLINKED, FILE_ADDED, FILE_WITHDRAWN"
        uuid actor FK "the membership of whoever did it"
        timestamptz occurred_at
        varchar note
    }

    letter_register_number {
        uuid institution_id PK
        varchar direction PK
        integer year PK
        integer last_number
    }
```

- A row of `letter` is an entry in the register describing a letter. It is not the letter.
- The official `reference_number` is not unique: several letters from one file can carry the
  same reference. The `register_number` is what identifies an entry.
- The database holds the rules of the register itself:
  - the status must suit the direction (`ck_letter_status`);
  - an outgoing letter has a reference (`ck_letter_outgoing_reference`);
  - exactly the incoming letters have a received date (`ck_letter_received_on`);
  - only an outgoing letter has a sent date, a sent one must have it and a prepared one
    cannot (`ck_letter_sent_on`);
  - exactly the withdrawn entries have a reason (`ck_letter_withdrawn_reason`).
- `letter_activity` is the entry's history. The application may only read it and add to it.
- `letter_register_number` works like `service_case_number`, with one counter per
  institution, direction and year.
- `letter_case_link` (added in `V0010`) says that a letter concerns a case: `letter_id`,
  `case_id`, `linked_by`, and `removed_by` / `removed_at` once the link is taken off. Both ids
  are paired with `institution_id`, so a letter can only be linked to a case of its own
  institution. A letter is linked to a case at most once at a time
  (`uq_letter_case_link_current`); removed links stay as rows.
- `letter_file` (added in `V0011`) is the record of a scanned copy: `letter_id`, `file_name`,
  `content_type`, `size_bytes`, `sha256`, `storage_key`, `uploaded_by`, and `withdrawn_by` /
  `withdrawn_at` / `withdrawn_reason` once it is withdrawn. The file's content is not in the
  database; it is in the object storage, at `storage_key`.
  - Only PDF, JPEG and PNG (`ck_letter_file_content_type`), from one byte to 10 MB
    (`ck_letter_file_size`).
  - `sha256` is the fingerprint of the content. The same content is attached to a letter at
    most once at a time (`uq_letter_file_current_content`); withdrawn rows do not count.
  - Who, when and why a file was withdrawn are recorded together or not at all
    (`ck_letter_file_withdrawn`).
  - `storage_key` is unique and begins with the institution:
    `institutions/{institution}/letters/{letter}/{random}`. It is never shown to anyone.
  - Rows are never deleted, and withdrawing a file does not remove its content from the storage.
- A case's timeline mentions its letters in words only. `service_case_activity` holds no
  reference to `letter`, so the case tables do not depend on the correspondence tables.

## Equipment transfer tables (institution-owned)

Added in Phase 6 (`V0012` to `V0014`).

```mermaid
erDiagram
    institution ||--o{ equipment_transfer : "has"
    location ||--o{ equipment_transfer : "from / to"
    institution_membership ||--o{ equipment_transfer : "requested by"
    service_case ||--o{ equipment_transfer : "belongs to"
    equipment_transfer ||--o{ equipment_transfer_activity : "history"
    equipment_transfer ||--o| equipment_transfer : "is sent back by"
    equipment_transfer ||--o{ equipment_transfer_file : "scans"

    equipment_transfer {
        uuid id PK
        uuid institution_id FK
        varchar transfer_number "TR-2026-0015, unique per institution"
        varchar status "REQUESTED, DISPATCHED, RECEIVED, CANCELLED, WITHDRAWN"
        varchar item_description
        varchar item_identifier "serial or inventory number"
        uuid asset_id FK "the asset it carries, optional (V0017)"
        varchar accessories
        varchar reason
        uuid from_location_id FK "or from_place"
        varchar from_place "an outside place, in words"
        uuid to_location_id FK "or to_place"
        varchar to_place "an outside place, in words"
        uuid requested_by FK "a membership"
        date dispatched_on
        varchar handed_over_by "a name, in words"
        varchar carried_by "a driver, a vehicle, a courier"
        varchar dispatch_note
        date received_on
        varchar received_by "a name, in words"
        varchar handed_back_to "a return only: who got the item back"
        varchar receipt_note
        varchar closed_reason "why it was cancelled or withdrawn"
        uuid case_id FK "the case it belongs to, if any"
        uuid return_of FK "the transfer this one sends back, if it is a return"
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }

    equipment_transfer_activity {
        uuid id PK
        uuid institution_id FK
        uuid transfer_id FK
        varchar activity_type "REQUESTED, DETAILS_CHANGED, DISPATCHED, RECEIVED, CANCELLED, WITHDRAWN, CASE_LINKED, CASE_UNLINKED, RETURN_REQUESTED, FILE_ADDED, FILE_WITHDRAWN"
        uuid actor FK "the membership of whoever did it"
        timestamptz occurred_at
        varchar note
    }

    equipment_transfer_number {
        uuid institution_id PK
        integer year PK
        integer last_number
    }
```

- The equipment is described in words on the transfer. A transfer can also name the asset it
  carries (`asset_id`, `V0017`); the words are then copied from the register at that moment.
- Each end of the journey is either a location of the institution or an outside place in
  words, never both and never neither (`ck_equipment_transfer_from`, `ck_equipment_transfer_to`).
- At least one end is the institution's own (`ck_equipment_transfer_own_end`), and the two
  ends are different locations (`ck_equipment_transfer_route`).
- Both location columns are paired with `institution_id`, so a transfer can only run between
  locations of its own institution.
- A transfer that is on its way or has arrived says when it left and who handed it over; one
  that was only asked for, or cancelled, says nothing about leaving
  (`ck_equipment_transfer_dispatch`).
- Only a transfer that left can have arrived, not before the day it left, and it says when and
  who took it in (`ck_equipment_transfer_receipt`).
- Exactly the cancelled and withdrawn transfers give a reason
  (`ck_equipment_transfer_closed_reason`). A withdrawn transfer keeps whatever it said.
- The people who hand over, carry and take in an item are names in words, not memberships:
  they are often not users. Which member recorded it is in the history.
- `case_id` is paired with `institution_id`, so a transfer can only belong to a case of its
  own institution. A transfer belongs to at most one case.
- A case's timeline mentions its transfers in words only, as it does its letters.
  `service_case_activity` holds no reference to a transfer, so cases do not depend on transfers.
- Where an item is, is not stored. It is worked out from the transfer's stage each time, and
  from its return once that has left.
- **Returns** (added in `V0014`). A return is a row of `equipment_transfer` like any other,
  whose `return_of` names the transfer it sends back.
  - `return_of` is paired with `institution_id`, so a return can only undo a transfer of its
    own institution (`fk_equipment_transfer_return_of`), and never itself
    (`ck_equipment_transfer_return_of`).
  - An item is sent back once: at most one return of a transfer stands at a time
    (`uq_equipment_transfer_open_return`). Cancelled and withdrawn returns do not count.
  - `handed_back_to` is the name of whoever got the item back. Only a return that has arrived
    can carry it (`ck_equipment_transfer_handed_back`).
  - That a return runs the opposite way, concerns the same item, starts from a transfer that
    has arrived and does not leave before that arrival are rules of the application. They
    compare two rows, which a check constraint cannot do.
- `equipment_transfer_file` (added in `V0014`) is the record of a scan that belongs to a
  transfer, such as the signed handover note. It is `letter_file` again with `transfer_id` in
  place of `letter_id`: the same columns, the same checks under `ck_equipment_transfer_file_…`
  names, the same content only once at a time (`uq_equipment_transfer_file_current_content`),
  rows never deleted. Its `storage_key` is
  `institutions/{institution}/transfers/{transfer}/{random}`.
- `equipment_transfer_activity` is the transfer's history. The application may only read it
  and add to it.
- `equipment_transfer_number` works like `service_case_number`, with one counter per
  institution and year.

## Asset tables (institution-owned)

Added in Phase 7 (`V0015`, `V0016`, `V0017`).

```mermaid
erDiagram
    institution ||--o{ asset : "has"
    location ||--o{ asset : "kept at"
    institution_membership ||--o{ asset : "registered by"
    asset ||--o{ asset_activity : "history"
    asset ||--o{ asset_assignment : "held by"
    asset ||--o{ asset_maintenance : "worked on"
    service_case ||--o{ asset_maintenance : "done under"
    asset ||--o{ service_case : "named by"
    asset ||--o{ equipment_transfer : "carried by"
    institution_membership ||--o{ asset_assignment : "holds"
    department ||--o{ asset_assignment : "has"

    asset {
        uuid id PK
        uuid institution_id FK
        varchar asset_number "AST-0042, unique per institution"
        varchar status "IN_USE, IN_STORE, UNDER_REPAIR, DISPOSED, WITHDRAWN"
        varchar category "DESKTOP, LAPTOP, MONITOR, PRINTER, SCANNER, UPS, NETWORK_DEVICE, SERVER, PROJECTOR, OTHER"
        varchar description "make and model, in words"
        varchar inventory_number "the institution's own, unique while not withdrawn"
        varchar serial_number "the manufacturer's"
        varchar physical_condition "GOOD, FAIR, POOR, NOT_WORKING"
        uuid location_id FK "where it is kept"
        varchar away_state "IN_TRANSIT or OUTSIDE, when it is somewhere else"
        varchar away_place "where that is, in words"
        varchar away_reference "the transfer that says so"
        date purchased_on
        varchar supplier
        numeric purchase_cost "rupees, two decimals"
        varchar purchase_reference "order, invoice or goods received note"
        date warranty_until "the last day of the warranty"
        varchar notes
        varchar withdrawn_reason "why the entry was made by mistake"
        date disposed_on "the day it left the institution"
        varchar disposal_method "CONDEMNED, SOLD, DONATED, TRANSFERRED_OUT, LOST, OTHER"
        varchar disposal_reason
        varchar disposal_reference "the paper that allowed it"
        uuid registered_by FK "a membership"
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }

    asset_activity {
        uuid id PK
        uuid institution_id FK
        uuid asset_id FK
        varchar activity_type "REGISTERED, DETAILS_CHANGED, ASSIGNED, UNASSIGNED, MOVED, STATUS_CHANGED, CONDITION_CHANGED, DISPOSED, WITHDRAWN, DISPATCHED, RECEIVED, TRANSFER_WITHDRAWN, MAINTENANCE_RECORDED, MAINTENANCE_WITHDRAWN"
        uuid actor FK "the membership of whoever did it"
        timestamptz occurred_at
        varchar note
    }

    asset_assignment {
        uuid id PK
        uuid institution_id FK
        uuid asset_id FK
        uuid holder_membership_id FK "the person, if a member"
        varchar holder_name "the person, in words, if not"
        uuid department_id FK "the department that has it"
        date assigned_on
        uuid assigned_by FK "the membership of whoever recorded it"
        varchar note
        date ended_on "empty for whoever holds it now"
        uuid ended_by FK "the membership of whoever recorded the end"
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }

    asset_maintenance {
        uuid id PK
        uuid institution_id FK
        uuid asset_id FK
        date performed_on "the day the work was done"
        varchar kind "REPAIR, SERVICE, UPGRADE, INSPECTION"
        varchar description "what was done"
        varchar performed_by "who did it, in words"
        numeric cost "rupees, two decimals"
        uuid case_id FK "the case it was done under, if any"
        uuid recorded_by FK "the membership of whoever wrote it down"
        varchar withdrawn_reason "why the record was entered by mistake"
        uuid withdrawn_by FK "the membership of whoever withdrew it"
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }

    asset_number {
        uuid institution_id PK
        integer last_number
    }
```

- A row of `asset` is one piece of equipment.
- `location_id` is paired with `institution_id`, so an asset can only be kept at a location of
  its own institution.
- **One inventory number, one asset.** `uq_asset_inventory_number` is a unique index on the
  number in lower case, so `BOR/INV/2021/0456` and `bor/inv/2021/0456` are the same number.
  It leaves out rows without a number and withdrawn rows: an entry made by mistake gives its
  number up.
- Serial numbers are not unique. Two manufacturers can use the same one.
- The database holds the rules of an entry itself:
  - the status, category and condition are ones the application knows (`ck_asset_status`,
    `ck_asset_category`, `ck_asset_condition`);
  - the description and every optional text are trimmed and not empty (`ck_asset_description`,
    `ck_asset_inventory_number`, `ck_asset_serial_number`, `ck_asset_supplier`,
    `ck_asset_purchase_reference`, `ck_asset_notes`);
  - a cost is not less than zero (`ck_asset_purchase_cost`);
  - a warranty does not end before the day of purchase (`ck_asset_warranty`);
  - exactly the withdrawn entries give a reason (`ck_asset_withdrawn_reason`);
  - exactly the disposed assets say when, how and why, and only they may name a reference
    (`ck_asset_disposal`, `ck_asset_disposal_method`);
  - an asset does not leave before the day it was bought (`ck_asset_disposed_after_purchase`).
- That an asset was not bought or disposed of in the future is a rule of the application: the
  database has no fixed idea of "today" for an institution.
- Whether an asset is under warranty is not stored. It is worked out from `warranty_until`
  each time.
- A disposed asset keeps its inventory number: `uq_asset_inventory_number` leaves out only
  withdrawn rows.
- **`asset_assignment` is the only record of who holds an asset.** `asset` has no holder
  columns that could disagree with it. A row is one period: from `assigned_on` until
  `ended_on`, or still running when `ended_on` is empty.
  - Somebody holds it: a member, a name in words or a department; and the person is named one
    way only (`ck_asset_assignment_holder`).
  - **One holder at a time.** `uq_asset_assignment_current` is a unique index on the asset for
    rows whose `ended_on` is empty, so an asset cannot have two running periods even if two
    requests arrive at once.
  - A period ends on a day and by someone, or not at all, and not before it began
    (`ck_asset_assignment_end`).
  - The asset, the holder, the department and both recorders are paired with `institution_id`,
    so none of them can belong to another institution.
  - The application may read rows, add them and end them. Who the holder was and from when
    cannot be rewritten by the application (the columns are not updatable in the entity), and
    no row can be deleted.
- `asset_activity` is the entry's history. The application may only read it and add to it.
- `asset_number` works like `service_case_number`, with one counter per institution and no
  year: an asset keeps its number for as long as it is kept.
- `V0015` also adds `ASSET_MANAGER` to the roles a membership can hold
  (`ck_membership_role_code`).
- **Cases and transfers can name an asset** (`V0017`): `service_case.asset_id` and
  `equipment_transfer.asset_id`, both optional and paired with `institution_id`
  (`fk_service_case_asset`, `fk_equipment_transfer_asset`), so neither can name an asset of
  another institution. The description and number they show stay in their own columns, copied
  when the asset was named; nothing is joined at read time, and the copy is not rewritten when
  the asset is corrected. A case that names an asset also describes it
  (`ck_service_case_asset_described`). Rows written before `V0017` name no asset and are left
  as they are.
- **Where an asset is right now, when that is not where it is kept:** `away_state`,
  `away_place` and `away_reference` on `asset`. They are all empty, or all filled: the state
  (`IN_TRANSIT` or `OUTSIDE`), the place in words, and the number of the transfer that says so.
  Only an asset still in the register's care can be away (`ck_asset_away`). `location_id` goes
  on saying where the asset is kept and changes only when it arrives at a location. The
  reference is a number in words and not a foreign key: the `asset` module does not know the
  transfer tables.
- **`asset_maintenance` is one piece of work done on an asset.**
  - The kind is one the application knows (`ck_asset_maintenance_kind`); what was done and by
    whom are trimmed and not empty (`ck_asset_maintenance_description`,
    `ck_asset_maintenance_performed_by`); a cost is not less than zero
    (`ck_asset_maintenance_cost`).
  - Exactly the withdrawn records say why and by whom (`ck_asset_maintenance_withdrawn`).
  - The asset, the case, and whoever wrote it down or withdrew it are paired with
    `institution_id`, so none of them can belong to another institution. `case_id` is the one
    place where the asset tables point at a case table; in the code the `asset` module still
    knows cases only through a question it asks.
  - The application may read rows, add them and withdraw them. What a record says cannot be
    rewritten by the application (the columns are not updatable in the entity), and no row can
    be deleted.
- **The service history is not a table.** It is read each time from `asset_assignment`,
  `asset_maintenance`, and the cases and transfers whose `asset_id` is the asset
  (`ix_service_case_asset`, `ix_equipment_transfer_asset`).
- `V0017` also adds `DISPATCHED`, `RECEIVED`, `TRANSFER_WITHDRAWN`, `MAINTENANCE_RECORDED` and
  `MAINTENANCE_WITHDRAWN` to the kinds of entry an asset's history can hold
  (`ck_asset_activity_type`).

## Incident tables (institution-owned)

Added in Phase 8 (`V0018`).

```mermaid
erDiagram
    institution ||--o{ incident : "has"
    institution_membership ||--o{ incident : "responsible for"
    asset ||--o{ incident : "at fault in"
    incident ||--o{ incident_location : "affects"
    location ||--o{ incident_location : "affected by"
    incident ||--o{ incident_case : "gathers"
    service_case ||--o{ incident_case : "part of"
    incident ||--o{ incident_activity : "timeline"

    incident {
        uuid id PK
        uuid institution_id FK
        varchar incident_number "INC-2026-0003, unique per institution"
        varchar status "OPEN, INVESTIGATING, MITIGATED, RESOLVED, CLOSED, WITHDRAWN"
        varchar category "NETWORK, INTERNET, EMAIL, SERVER, SOFTWARE, SECURITY, POWER, OTHER"
        varchar severity "LOW, MEDIUM, HIGH, CRITICAL"
        boolean major "a major incident, whatever its severity"
        varchar title
        varchar description
        timestamptz started_at "when the disruption began"
        timestamptz restored_at "when things worked again"
        uuid asset_id FK "the asset at fault, optional"
        uuid assigned_to FK "membership of whoever is responsible"
        uuid recorded_by FK "membership of whoever wrote it down"
        varchar resolution "what put it right"
        varchar withdrawn_reason
        bigint version
    }
    incident_location {
        uuid id PK
        uuid institution_id FK
        uuid incident_id FK
        uuid location_id FK
        uuid added_by FK
        uuid removed_by FK
        timestamptz removed_at "empty while the location is affected"
    }
    incident_case {
        uuid id PK
        uuid institution_id FK
        uuid incident_id FK
        uuid case_id FK
        uuid linked_by FK
        uuid removed_by FK
        timestamptz removed_at "empty while the case is part of the incident"
    }
    incident_activity {
        uuid id PK
        uuid institution_id FK
        uuid incident_id FK
        varchar activity_type "RECORDED, DETAILS_CHANGED, STATUS_CHANGED, ASSIGNED, UPDATE, CASE_LINKED, CASE_UNLINKED, WITHDRAWN"
        uuid actor FK "membership"
        timestamptz occurred_at
        varchar from_status
        varchar to_status
        varchar note
    }
    incident_number {
        uuid institution_id PK
        int year PK
        int last_number
    }
```

All five follow the pattern for institution-owned tables below: `institution_id`, row-level
security, and foreign keys paired with `institution_id`.

- **The stage and what it needs are held together** (`ck_incident_resolved`): an incident that
  is `RESOLVED` or `CLOSED` says when things worked again and what put it right; one that is
  `MITIGATED` says when things worked again and no resolution yet; one that is `OPEN` or
  `INVESTIGATING` says neither. A withdrawn incident keeps whatever it said.
- Things do not work again before they stopped (`ck_incident_restored`). How long things were
  down is not stored; it is worked out from the two times.
- Exactly the withdrawn incidents say why (`ck_incident_withdrawn_reason`).
- The status, category and severity are ones the application knows (`ck_incident_status`,
  `ck_incident_category`, `ck_incident_severity`); the title is trimmed and not empty, the
  description not empty (`ck_incident_title`, `ck_incident_description`).
- Somebody is always responsible: `assigned_to` is never empty. The asset, whoever is
  responsible and whoever wrote the incident down are paired with `institution_id`, so none
  of them can belong to another institution.
- **`incident_location` and `incident_case` are never deleted from.** A location that is no
  longer affected, or a case that was taken off, keeps its row with `removed_at` and
  `removed_by`, both filled or both empty (`ck_incident_location_removed`,
  `ck_incident_case_removed`).
  - A location is on an incident once at a time (`uq_incident_location_current`, a unique
    index on the rows whose `removed_at` is empty).
  - **A case is part of one incident at a time.** `uq_incident_case_current` is a unique index
    on the case alone for rows whose `removed_at` is empty, so two requests arriving at once
    cannot put one case into two incidents.
  - `incident_case.case_id` is where the incident tables point at a case table. The case
    tables do not point back: a case does not know it is part of an incident.
- `incident_activity` is the incident's timeline, progress updates included. The application
  may only read it and add to it.
- `incident_number` works like `service_case_number`: one counter per institution and year.
- **An incident shows in the service history of the asset at fault** without a table of its
  own: it is read from `incident.asset_id` (`ix_incident_asset`).
- `V0018` also adds `INCIDENT_LINKED`, `INCIDENT_UNLINKED`, `INCIDENT_MITIGATED`,
  `INCIDENT_RESOLVED`, `INCIDENT_REOPENED` and `INCIDENT_WITHDRAWN` to the kinds of entry a
  case's timeline can hold (`ck_case_activity_type`).

## Problem tables (institution-owned)

Added in Phase 8 (`V0019`).

```mermaid
erDiagram
    institution ||--o{ problem : "has"
    institution_membership ||--o{ problem : "responsible for"
    asset ||--o{ problem : "keeps happening to"
    problem ||--o{ problem_incident : "is behind"
    incident ||--o{ problem_incident : "caused by"
    problem ||--o{ problem_case : "is behind"
    service_case ||--o{ problem_case : "caused by"
    problem ||--o{ problem_action : "to be done"
    institution_membership ||--o{ problem_action : "is to do"
    problem ||--o{ problem_activity : "timeline"

    problem {
        uuid id PK
        uuid institution_id FK
        varchar problem_number "PRB-2026-0002, unique per institution"
        varchar status "OPEN, INVESTIGATING, IDENTIFIED, RESOLVED, CLOSED, WITHDRAWN"
        varchar category "HARDWARE, NETWORK, INTERNET, EMAIL, SERVER, SOFTWARE, SECURITY, POWER, OTHER"
        varchar title
        varchar description
        varchar root_cause "from IDENTIFIED on"
        varchar workaround "what to do meanwhile, optional"
        boolean known_issue "needs a workaround"
        uuid asset_id FK "the asset it keeps happening to, optional"
        uuid assigned_to FK "membership of whoever is responsible"
        uuid recorded_by FK "membership of whoever wrote it down"
        varchar resolution "what was done about the cause"
        varchar withdrawn_reason
        bigint version
    }
    problem_incident {
        uuid id PK
        uuid institution_id FK
        uuid problem_id FK
        uuid incident_id FK
        uuid linked_by FK
        uuid removed_by FK
        timestamptz removed_at "empty while the incident is linked"
    }
    problem_case {
        uuid id PK
        uuid institution_id FK
        uuid problem_id FK
        uuid case_id FK
        uuid linked_by FK
        uuid removed_by FK
        timestamptz removed_at "empty while the case is linked"
    }
    problem_action {
        uuid id PK
        uuid institution_id FK
        uuid problem_id FK
        varchar description "what is to be done"
        uuid assigned_to FK "membership of whoever is to do it"
        date due_on "by when"
        varchar status "OPEN, DONE, DROPPED"
        uuid added_by FK
        timestamptz closed_at
        uuid closed_by FK
        varchar closed_note "what came of it, or why it was dropped"
        bigint version
    }
    problem_activity {
        uuid id PK
        uuid institution_id FK
        uuid problem_id FK
        varchar activity_type "RECORDED, DETAILS_CHANGED, STATUS_CHANGED, ASSIGNED, UPDATE, INCIDENT_LINKED, …, ACTION_ADDED, …, WITHDRAWN"
        uuid actor FK "membership"
        timestamptz occurred_at
        varchar from_status
        varchar to_status
        varchar note
    }
    problem_number {
        uuid institution_id PK
        int year PK
        int last_number
    }
```

All seven follow the pattern for institution-owned tables below: `institution_id`, row-level
security, and foreign keys paired with `institution_id`.

- **The stage and what it needs are held together.** A problem that is `IDENTIFIED`,
  `RESOLVED` or `CLOSED` says its root cause, and one that is `OPEN` or `INVESTIGATING` says
  none (`ck_problem_root_cause`). One that is `RESOLVED` or `CLOSED` says what was done about
  it, and one at an earlier stage does not (`ck_problem_resolved`). A withdrawn problem keeps
  whatever it said.
- **A known issue says what to do meanwhile** (`ck_problem_known_issue`): `known_issue` needs
  a `workaround`, and a workaround is never blank.
- Exactly the withdrawn problems say why (`ck_problem_withdrawn_reason`).
- The status and category are ones the application knows (`ck_problem_status`,
  `ck_problem_category`); the title is trimmed and not empty, the description not empty
  (`ck_problem_title`, `ck_problem_description`).
- Somebody is always responsible: `assigned_to` is never empty. The asset, whoever is
  responsible and whoever wrote the problem down are paired with `institution_id`, so none
  of them can belong to another institution.
- **`problem_incident` and `problem_case` are never deleted from.** An incident or case that
  was taken off keeps its row with `removed_at` and `removed_by`, both filled or both empty
  (`ck_problem_incident_removed`, `ck_problem_case_removed`).
  - An incident or a case is on one problem once at a time (`uq_problem_incident_current`,
    `uq_problem_case_current`: unique indexes on problem and incident, or problem and case,
    for rows whose `removed_at` is empty).
  - **It can be on several problems.** This is unlike `incident_case`, where the unique index
    is on the case alone.
  - These two tables are where the problem tables point at incident and case tables. Neither
    points back: an incident or a case does not know a problem is behind it.
- **A corrective action says what, who and by when**: `description`, `assigned_to` and
  `due_on` are never empty, and the description is not blank
  (`ck_problem_action_description`). An open action says nothing
  about how it ended; a done or dropped one says when and by whom, and a dropped one says why
  (`ck_problem_action_closed`). Whether an action is late is not stored; it is worked out
  from `due_on`.
- **That a problem cannot be resolved while actions are open is held by the application**,
  not by a constraint: it spans two tables.
- `problem_activity` is the problem's timeline, updates and what happened to its actions
  included. The application may only read it and add to it.
- `problem_number` works like `service_case_number`: one counter per institution and year.
- **A problem shows in the service history of the asset it is about** without a table of its
  own: it is read from `problem.asset_id` (`ix_problem_asset`).
- **Where trouble repeats is not stored at all.** It is counted from `service_case` and
  `incident` each time it is asked for.

## Procurement tables (institution-owned)

Added in Phase 8 (`V0020`); approval, ordering, receiving and `procurement_asset` in `V0021`.

```mermaid
erDiagram
    institution ||--o{ procurement_request : "has"
    department ||--o{ procurement_request : "is for"
    institution_membership ||--o{ procurement_request : "asked by"
    service_case ||--o{ procurement_request : "came from"
    asset ||--o{ procurement_request : "repairs or replaces"
    procurement_request ||--o{ procurement_item : "asks for"
    procurement_request ||--o{ procurement_quotation : "was offered"
    procurement_quotation ||--o{ procurement_quotation_file : "scanned as"
    procurement_request ||--o{ procurement_activity : "timeline"
    procurement_quotation ||--o{ procurement_request : "approved on"
    procurement_request ||--o{ procurement_asset : "brought"
    procurement_item ||--o{ procurement_asset : "bought as"
    asset ||--o| procurement_asset : "came from"

    procurement_request {
        uuid id PK
        uuid institution_id FK
        varchar request_number "PR-2026-0003, unique per institution"
        varchar status "DRAFT, SUBMITTED, DEPARTMENT_APPROVED, APPROVED, ORDERED, RECEIVED, CLOSED, REJECTED, CANCELLED"
        varchar kind "EQUIPMENT, SOFTWARE, REPAIR_SERVICE, OTHER"
        varchar title
        varchar justification "why it is needed"
        uuid department_id FK "the department it is for"
        date needed_by
        uuid case_id FK "the case it came from, optional"
        uuid asset_id FK "the asset being repaired or replaced, optional"
        uuid requested_by FK "membership of whoever asks"
        timestamptz submitted_at "empty while it is a draft"
        varchar cancelled_reason
        uuid department_approved_by FK "membership, first step"
        timestamptz department_approved_at
        varchar department_approval_note
        uuid approved_by FK "membership, final step"
        timestamptz approved_at
        varchar approval_note
        uuid approved_quotation_id FK "the quotation it was approved on"
        numeric approved_amount "that quotation's amount when approved"
        uuid rejected_by FK
        timestamptz rejected_at
        varchar rejected_reason
        varchar order_reference
        date ordered_on
        date expected_on "when the delivery is expected"
        date received_on
        varchar receipt_reference "delivery note or invoice"
        varchar closing_note
        bigint version
    }
    procurement_asset {
        uuid id PK
        uuid institution_id FK
        uuid request_id FK
        uuid item_id FK "the line it was bought as"
        uuid asset_id FK "unique: an asset comes from one request"
        uuid registered_by FK "membership"
        timestamptz registered_at
    }
    procurement_item {
        uuid id PK
        uuid institution_id FK
        uuid request_id FK
        int line_number "1 for the first line"
        varchar description
        int quantity
        numeric estimated_unit_price "in rupees"
        uuid removed_by FK
        timestamptz removed_at "empty while the line is on the request"
    }
    procurement_quotation {
        uuid id PK
        uuid institution_id FK
        uuid request_id FK
        varchar supplier
        varchar supplier_reference
        date quoted_on
        numeric amount "the whole offer, in rupees"
        date valid_until
        varchar note
        uuid added_by FK
        boolean recommended "the one to go with"
        varchar recommended_reason
        uuid withdrawn_by FK
        timestamptz withdrawn_at
        varchar withdrawn_reason
        bigint version
    }
    procurement_quotation_file {
        uuid id PK
        uuid institution_id FK
        uuid quotation_id FK
        varchar file_name
        varchar content_type "PDF, JPEG or PNG"
        bigint size_bytes
        varchar sha256
        varchar storage_key "where the content is kept"
        uuid uploaded_by FK
        uuid withdrawn_by FK
        timestamptz withdrawn_at
        varchar withdrawn_reason
    }
    procurement_activity {
        uuid id PK
        uuid institution_id FK
        uuid request_id FK
        varchar activity_type "RECORDED, DETAILS_CHANGED, STATUS_CHANGED, QUOTATION_ADDED, …, FILE_WITHDRAWN, ASSET_REGISTERED"
        uuid actor FK "membership"
        timestamptz occurred_at
        varchar from_status
        varchar to_status
        varchar note
    }
    procurement_request_number {
        uuid institution_id PK
        int year PK
        int last_number
    }
```

All six follow the pattern for institution-owned tables below: `institution_id`, row-level
security, and foreign keys paired with `institution_id`.

- **The stage and what it needs are held together.** A draft has not been handed in and
  everything further on says when it was (`ck_procurement_request_submitted`); a cancelled
  request keeps whatever it said, so it shows how far it had come. Exactly the cancelled
  requests say why (`ck_procurement_request_cancelled_reason`).
- **Each step leaves its mark, and a stage cannot be reached without the marks before it.**
  From `DEPARTMENT_APPROVED` on, the request says who approved it for the department and
  when; a draft or submitted request does not, so one that was sent back starts afresh
  (`ck_procurement_request_department_approval`). From `APPROVED` on it says who gave the
  final approval, on which quotation and for what amount, and that comes only after the
  department's (`ck_procurement_request_final_approval`). From `ORDERED` on it has an order
  reference and day (`ck_procurement_request_order`); exactly the received and closed
  requests say when it arrived, not before it was ordered
  (`ck_procurement_request_receipt`); exactly the closed ones have a closing note
  (`ck_procurement_request_closing`); exactly the rejected ones say who, when and why
  (`ck_procurement_request_rejection`).
- **Nobody decides their own request, in the database too.** Whoever approved for the
  department, gave the final approval or rejected is never whoever asked
  (`ck_procurement_request_not_own_decision`).
- **A request is approved only on a quotation of its own.**
  `fk_procurement_request_approved_quotation` pairs the request's `id` with
  `approved_quotation_id` against the quotation's `request_id` and `id`
  (`uq_procurement_quotation_request`). `approved_amount` is a copy on purpose: it is what
  was approved, whatever happens to the quotation's row afterwards.
- **`procurement_asset` says which asset came from which line of which request.** It is
  written once and never changed (the application may only read it and add to it). The line
  must belong to the same request (`fk_procurement_asset_item` against
  `uq_procurement_item_request`), and an asset comes from one request
  (`uq_procurement_asset_asset`). **That a line gives no more assets than its quantity is
  held by the application**, which locks the request while it counts. What becomes of the
  asset afterwards is the register's business; the supplier, cost and dates are copied into
  the asset's own row when it is entered.
- The status and kind are ones the application knows (`ck_procurement_request_status`,
  `ck_procurement_request_kind`); the title is trimmed and not empty, the justification not
  empty (`ck_procurement_request_title`, `ck_procurement_request_justification`).
- A request is always for a department and asked by someone: neither is ever empty. The
  department, the case, the asset and whoever asks are paired with `institution_id`, so none
  of them can belong to another institution.
- **`procurement_item` is never deleted from.** A line taken off a draft keeps its row with
  `removed_at` and `removed_by`, both filled or both empty (`ck_procurement_item_removed`). A
  request has one line with each number at a time (`uq_procurement_item_current`, a unique
  index on the rows whose `removed_at` is empty). A line asks for at least one, at a price
  that is not negative (`ck_procurement_item_quantity`, `ck_procurement_item_price`).
- **Totals are not stored.** What a line and a request are thought to cost is worked out from
  quantity and price each time.
- **Money is `numeric(14, 2)`**, in rupees: exact, never a floating-point number.
- **A quotation added by mistake is withdrawn, not deleted**: who, when and why are recorded
  together or not at all (`ck_procurement_quotation_withdrawn`). An offer is for more than
  nothing and does not stop being valid before it was made
  (`ck_procurement_quotation_amount`, `ck_procurement_quotation_valid_until`).
- **A request recommends at most one quotation.** `uq_procurement_quotation_recommended` is a
  unique index on the request for rows that are `recommended`, so two requests arriving at
  once cannot recommend two. Only the recommended quotation gives a reason for being
  recommended, and a withdrawn quotation is not recommended
  (`ck_procurement_quotation_recommended`).
- **That a quotation which is not the cheapest needs a reason is held by the application**,
  not by a constraint: it compares rows.
- `procurement_quotation_file` works like `letter_file` and `equipment_transfer_file`: the
  record is here and the content in the file storage, under the institution's own prefix. The
  same scan is on a quotation once at a time
  (`uq_procurement_quotation_file_current_content`).
- `procurement_activity` is the request's timeline. The application may only read it and add
  to it.
- `procurement_request_number` works like `service_case_number`: one counter per institution
  and year.
- `procurement_request.case_id` is where the procurement tables point at a case table, and
  `asset_id` at the register. Neither points back: a case or an asset does not know a request
  names it. **A request shows in the service history of its asset** without a table of its
  own: it is read from `asset_id` (`ix_procurement_request_asset`).
- `V0020` also adds `PROCUREMENT_SUBMITTED`, `PROCUREMENT_RETURNED` and `PROCUREMENT_CANCELLED`
  to the kinds of entry a case's timeline can hold (`ck_case_activity_type`), and `V0021`
  adds `PROCUREMENT_APPROVED`, `PROCUREMENT_REJECTED`, `PROCUREMENT_ORDERED` and
  `PROCUREMENT_RECEIVED`.

## Notification table (institution-owned)

Added in Phase 8 (`V0022`).

```mermaid
erDiagram
    institution ||--o{ notification : "has"
    institution_membership ||--o{ notification : "is told"
    institution_membership ||--o{ notification : "did it"

    notification {
        uuid id PK
        uuid institution_id FK
        uuid recipient FK "the member whose inbox it is in"
        varchar kind "what happened, or what is waiting"
        varchar subject_type "CASE, TRANSFER, INCIDENT, PROBLEM, PROCUREMENT_REQUEST, ASSET"
        uuid subject_id "the record it is about"
        varchar subject_reference "as people quote it: IT-2026-0042"
        uuid subject_part_id "one corrective action of a problem, else empty"
        varchar message "at most 500 characters"
        uuid actor FK "who did it; empty for a reminder"
        timestamptz occurred_at
        timestamptz read_at "empty until read"
    }
```

- **One row is one notification in one member's inbox.** When five people are told of the
  same thing there are five rows, so each has a read mark of their own.
- `recipient` and `actor` point at `institution_membership` with the institution in the key
  (`fk_notification_recipient`, `fk_notification_actor`), so a notification cannot be for, or
  by, a member of another institution.
- **`subject_id` has no foreign key.** It can be a row of six different tables;
  `subject_type` says which. Nothing is lost by that: none of those tables ever has a row
  deleted, and the record's number is kept in `subject_reference` so the inbox can be shown
  without opening the record.
- `ck_notification_kind` and `ck_notification_subject_type` list what the application may
  write. A new kind of notification needs a migration, like a new kind of timeline entry.
- **Nobody is told of what they did themselves** in the database too:
  `ck_notification_not_own` refuses a row whose `actor` is its `recipient`.
- **Only the read mark can change.** The application's database role may `SELECT` and
  `INSERT`, and `UPDATE` only the column `read_at`. It cannot rewrite a message, move a
  notification to another inbox, or delete one.
- `ix_notification_inbox` serves the inbox (newest first), the partial index
  `ix_notification_unread` the unread count, and `ix_notification_subject` the question "was
  this person already reminded of this lately?".
- **Reminders have no table of their own.** Whether a reminder is due again is read from the
  notifications already written: the same `recipient`, `kind`, `subject_id` (and
  `subject_part_id`, where there is one) within the last 7 days.
- Row-level security (`institution_isolation`) applies as on every institution-owned table.

## Reports (no tables, three indexes)

Added in Phase 8 (`V0023`). **Reporting stores nothing.** Every report is counted from the
tables above at the moment it is asked for, with `GROUP BY` queries in the module each table
belongs to, under the same row-level security as every other query. Nothing can fall behind
the records.

What `V0023` adds is three indexes, because nothing before reports asked for "the records of
a period":

- `ix_service_case_created` on `service_case (institution_id, created_at)`: cases reported
  in a period.
- `ix_service_case_closed` on `service_case (institution_id, closed_at)`, for closed cases
  only: cases closed in a period.
- `ix_asset_maintenance_performed` on `asset_maintenance (institution_id, performed_on)`,
  leaving out withdrawn records: maintenance done in a period.

The rest was there already: cases by status (`ix_service_case_status`), assets by status,
category and location, and the current holder of an asset (`uq_asset_assignment_current`).

## Audit tables

Added in Phase 8 (`V0024`). Two logs of who did what and when. Both are written at the moment
the thing happens, in its transaction, and **the application's database role may only
`SELECT` and `INSERT`**: no line can be changed or removed, whoever asks the application to.

### `audit_event` (institution-owned)

One line per thing done in an institution. Follows the pattern for institution-owned tables
(row-level security on `institution_id`).

| Column | Meaning |
|---|---|
| `id`, `institution_id` | As everywhere |
| `occurred_at` | When |
| `actor` | The membership of whoever did it. `NULL` when the platform's administration did (inviting the institution's administrator). Foreign key to `institution_membership` |
| `area` | The kind of thing: `MEMBER`, `STRUCTURE`, `CASE`, `LETTER`, `TRANSFER`, `ASSET`, `INCIDENT`, `PROBLEM`, `PROCUREMENT`, `REPORT`, `AUDIT` (checked) |
| `action` | What was done, in capitals with underscores (format checked). Not a fixed list: every record's history has its own names, and a new one must not need a migration here |
| `subject_id` | The record it was done to. No foreign key: it can be any kind of record. `NULL` for a download of a report or of the log |
| `subject_reference` | The record as people quote it: a number, an email, a code |
| `summary` | A sentence saying what happened, up to 1000 characters |

Indexes: by time (`ix_audit_event_time`), by actor and time, by subject and time, by area and
time: the four ways the log is searched.

### `platform_audit_event` (not institution-owned)

Signing in and out, and what Platform Administrators do. It holds nothing of any
institution's records, so it is outside row-level security; only Platform Administrators are
shown it.

| Column | Meaning |
|---|---|
| `occurred_at` | When |
| `actor` | The account of whoever did it. `NULL` when nobody was signed in (a failed sign-in). Foreign key to `user_account` |
| `action` | `SIGNED_IN`, `SIGN_IN_FAILED`, `SIGN_IN_BLOCKED`, `SIGNED_OUT`, `INSTITUTION_CREATED`, `INSTITUTION_CHANGED`, `INSTITUTION_ACTIVATED`, `INSTITUTION_SUSPENDED`, `INSTITUTION_REINSTATED`, `INSTITUTION_DEACTIVATED`, `ADMINISTRATOR_INVITED` (checked) |
| `subject_type`, `subject_id`, `subject_reference` | What it is about: an `ACCOUNT` (with its email) or an `INSTITUTION` (with its code). All `NULL` for a sign-in that named an address no account has |
| `summary` | A sentence saying what happened |
| `ip_address` | Where the request came from. Signing in and out only |

The older `institution_status_change` table stays as it is: it is the institution's status
history, shown with the institution. The log repeats those changes among everything else.

## The pattern for institution-owned tables

Memberships, departments and locations already follow it. Cases, assets and letters will too.
Every such table must be built like this, as defined in migration `V0003`:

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

**Institution-owned data must be read and written inside a transaction.** The application
tells the database which institution (and which signed-in user) the work is for at the moment
a transaction begins. A query run with no transaction counts as belonging to no institution
and returns nothing. Repositories for institution-owned entities are therefore annotated
`@Transactional(readOnly = true)`, because Spring Data only makes its built-in methods
transactional, not the query methods declared on a repository.

`InstitutionTableConventionIT` inspects the database and fails the build if any table with an
`institution_id` column is missing a required column, row-level security, a policy, or the
`(institution_id, id)` key. `InstitutionIsolationIT` proves both layers work, each on its own,
against a test-only table built to this pattern.

### What this does and does not protect against

It protects against application mistakes: a forgotten filter, a hand-written query, a bug in
a new feature. It does not protect against someone who can run arbitrary SQL as
`civicdesk_app`, because that account is trusted to say which institution it is working for.
Protecting the application's own credentials remains essential.
