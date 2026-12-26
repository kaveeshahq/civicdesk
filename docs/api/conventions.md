# API conventions

Rules every endpoint follows. They exist so that clients can rely on one shape everywhere.

## Paths

- All endpoints live under `/api/v1`.
- Platform administration: `/api/v1/platform/...` (for example `/api/v1/platform/institutions`).
- Resource names are plural nouns in kebab-case.
- State changes that are not plain edits are `POST` actions on the resource:
  `POST /api/v1/platform/institutions/{id}/suspend`.
- Resources are addressed by their UUID. Business codes such as an institution code can be
  used to filter, never as a path identifier.

## Requests and responses

- JSON, camelCase property names.
- Every `POST`, `PUT`, `PATCH` or `DELETE` must send `Content-Type: application/json`, even
  when it has no body. Anything else is answered `415`. This blocks forged cross-site form
  posts.
- The one exception is a file upload: a `POST` to a path ending in `/files` is sent as
  `multipart/form-data`, with the file in a part named `file`. An upload is refused straight
  away, before any of it is read, unless it carries the CSRF token header.
- Timestamps are ISO-8601 in UTC (`2026-11-28T12:30:00Z`).
- A single resource is returned as-is, with no wrapper object.
- Creating a resource returns `201` with a `Location` header.
- Updates carry the `version` last read by the client. A stale version returns `409`.

## Pagination

- `page` (starting at 0), `size` (default 20, maximum 100) and `sort`. A case's timeline
  defaults to 50.
- Only documented fields can be sorted on.
- Shape: `{ "content": [...], "page": { "size", "number", "totalElements", "totalPages" } }`.

## Errors

Every error is an RFC 9457 problem document (`application/problem+json`):

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "An institution with code 'BOR' already exists.",
  "code": "institution.code-already-exists",
  "requestId": "0193a5c2-7d1e-7c3a-9f4b-2a6d8e1f0b3c"
}
```

- `code` is stable and machine-readable. Clients branch on `code`, never on `detail`.
- `requestId` matches the `X-Request-Id` response header and the server logs.
- Validation failures use code `validation.failed` and add
  `"errors": [{ "field": "name", "message": "must not be blank" }]`.
- Responses never contain stack traces, SQL or internal class names.

| Status | Meaning | Typical `code` |
|---|---|---|
| 400 | Malformed or invalid request | `validation.failed`, `request.invalid` |
| 401 | Not signed in | `auth.unauthenticated` |
| 403 | Signed in, not permitted | `auth.forbidden` |
| 404 | Not found, or not visible to the caller | `<resource>.not-found` |
| 409 | Valid request that conflicts with current state | `<resource>.<reason>` |
| 413 | An uploaded file is too big | `file.too-large` |
| 415 | A change not sent as JSON (or an upload not sent as a form) | `request.unsupported-media-type` |
| 500 | Unexpected server error | `internal.error` |
| 503 | The file storage cannot be reached; try again | `storage.unavailable` |

## Security

- Sign-in creates a server-side session, held by the browser in the `CIVICDESK_SESSION`
  cookie. The cookie is `HttpOnly` (scripts cannot read it), `SameSite=Lax`, and `Secure` in
  production. A session ends after 30 minutes without a request.
- Every request that changes something must carry a CSRF token: the value of the
  `XSRF-TOKEN` cookie, sent back in the `X-XSRF-TOKEN` header. Without it the answer is `403`
  with code `auth.csrf-token-invalid`. The token is replaced at sign-in, so read it from the
  cookie each time.
- Permissions are re-read from the database on every request. Revoking a grant or disabling
  an account takes effect on that person's very next request, without waiting for them to
  sign in again.
- A `401` never carries a `WWW-Authenticate` header, so browsers do not show their own
  password prompt.
- Default-deny: an endpoint is unreachable until it is explicitly opened in `SecurityConfig`.
- Authorization is checked on the server for every request. Hiding something in a client is
  not access control.
- A request for another institution's resource is answered `404`, not `403`, so that the
  existence of the resource is not revealed.

## Sign-in endpoints

| Method and path | Purpose |
|---|---|
| `GET /api/v1/auth/csrf` | Returns the CSRF token and the header to send it in. Also sets the `XSRF-TOKEN` cookie. Open to everyone. |
| `POST /api/v1/auth/login` | Body: `{"email": "...", "password": "..."}`. Starts a session and returns the user. Needs a CSRF token. |
| `GET /api/v1/auth/me` | The signed-in user: `id`, `email`, `displayName`, `platformAdministrator`. |
| `POST /api/v1/auth/logout` | Ends the session. Answers `204`. Needs a CSRF token. |

A typical client: `GET /auth/csrf`, then `POST /auth/login` with the token, then use the API,
sending the current `XSRF-TOKEN` cookie value in `X-XSRF-TOKEN` on every change.

Sign-in errors:

- `auth.invalid-credentials` (`401`): the same answer for an unknown email, a wrong password
  and a disabled account, so the response does not reveal which emails have accounts.
- `auth.too-many-attempts` (`429`): five failed attempts for one email within 15 minutes
  block further attempts for that email until the 15 minutes are over.

## Institution endpoints (Platform Administrators)

All under `/api/v1/platform/institutions`. Full details are in the Swagger page.

| Method and path | Purpose |
|---|---|
| `POST /` | Create an institution. It starts as `PENDING`. |
| `GET /?status=&q=&page=&size=&sort=` | List, filtered by status and by text in the name or code. Sortable by `code`, `name`, `status`, `createdAt`, `updatedAt`. |
| `GET /{id}` | Get one institution. |
| `PUT /{id}` | Replace its details. Needs `version`. The code can change only while `PENDING`. |
| `POST /{id}/activate` | `PENDING` → `ACTIVE`. |
| `POST /{id}/suspend` | `ACTIVE` → `SUSPENDED`. Body: `{"reason": "..."}`. |
| `POST /{id}/reinstate` | `SUSPENDED` → `ACTIVE`. |
| `POST /{id}/deactivate` | Any status → `DEACTIVATED`, permanently. Body: `{"reason": "..."}`. |
| `GET /{id}/status-history` | Every status change, oldest first, with who and why. |

Error codes specific to institutions: `institution.not-found`,
`institution.code-already-exists`, `institution.code-locked`,
`institution.invalid-status-transition`, `institution.stale-version`,
`institution.deactivated`.

## Invitations and memberships

People join an institution by invitation. The invitation token is returned once, when the
invitation is issued, and is passed to the person as a link. The frontend expects the link in
the form `<address of the app>/invitation#token=<token>`: what follows `#` is not sent to any
server, so the token stays out of server and proxy logs.

| Method and path | Who | Purpose |
|---|---|---|
| `POST /api/v1/platform/institutions/{id}/administrators` | Platform Administrator | Body: `{"email", "displayName"}`. Invites a person as Institution Administrator and returns the token. Repeating it before they accept issues a new token and cancels the old one. |
| `POST /api/v1/invitations/lookup` | Anyone with the token | Body: `{"token"}`. Shows the institution, the email, and whether a password must be chosen. |
| `POST /api/v1/invitations/accept` | Anyone with the token | Body: `{"token", "password"}`. A new person sets their password (12 to 200 characters). Someone who already has an account must be signed in to it instead, and their password is not changed. |
| `GET /api/v1/me/institutions` | Signed-in user | The institutions the caller is an active member of. |
| `GET /api/v1/institutions/{id}/membership` | Active member | The caller's roles and permissions in that institution. |

Rules:

- An institution can be activated only once at least one Institution Administrator has been
  invited (`institution.activation-blocked` otherwise).
- A Platform Administrator can never be a member of an institution, and cannot enter one.
- The token goes in the request body, never in the URL, so it does not appear in logs.

Error codes: `invitation.invalid` (wrong, used, expired or cancelled link; one answer for
all), `invitation.password-required`, `invitation.sign-in-required`,
`membership.already-exists`, `membership.platform-administrator-not-allowed`,
`institution.not-open-for-invitations`, `institution.activation-blocked`.

## Working inside an institution

Everything that belongs to an institution lives under `/api/v1/institutions/{institutionId}/`.
The id in the URL is only a claim. On every request the server checks that the signed-in user
is an active member and that the institution is `ACTIVE`, and gives the request the
permissions of the user's roles there. Removing a member, changing their roles or suspending
the institution therefore takes effect on the very next request.

| Situation | Answer |
|---|---|
| Not signed in | `401 auth.unauthenticated` |
| No such institution, not a member, membership suspended or removed, or the id is malformed | `404 institution.not-found` (identical in every case) |
| Member, but the institution is suspended, pending or deactivated | `409 institution.not-active` |
| Platform Administrator | `403 institution.platform-administrator-not-allowed` |
| Member without the permission the endpoint needs | `403 auth.forbidden` |

Roles and what they permit so far:

| Role | Permissions |
|---|---|
| `INSTITUTION_ADMIN` | Everything the IT Officer has, plus `institution.member.manage`, `institution.structure.manage`, `institution.case.approve`, `institution.procurement.approve` and `institution.audit.view` |
| `IT_OFFICER` | `institution.member.view`, `institution.structure.view`, `institution.case.report`, `institution.case.view-all`, `institution.case.manage`, `institution.correspondence.view`, `institution.correspondence.manage`, `institution.transfer.view`, `institution.transfer.manage`, `institution.asset.view`, `institution.asset.manage`, `institution.asset.view-own`, `institution.incident.view`, `institution.incident.manage`, `institution.incident.view-current`, `institution.problem.view`, `institution.problem.manage`, `institution.procurement.request`, `institution.procurement.manage`, `institution.report.view` |
| `ASSET_MANAGER` | `institution.member.view`, `institution.structure.view`, `institution.case.report`, `institution.asset.view`, `institution.asset.manage`, `institution.asset.view-own`, `institution.incident.view-current`, `institution.procurement.request`, `institution.procurement.manage`, `institution.report.view` |
| `DEPARTMENT_MANAGER` | `institution.member.view`, `institution.structure.view`, `institution.case.report`, `institution.case.view-department`, `institution.case.approve`, `institution.asset.view-own`, `institution.asset.view-department`, `institution.incident.view-current`, `institution.procurement.request`, `institution.procurement.view-department`, `institution.procurement.approve-department`, `institution.report.view` |
| `STAFF` | `institution.structure.view`, `institution.case.report`, `institution.asset.view-own`, `institution.incident.view-current` |

A member may hold several roles; their permissions are added together.

## Cases

Under `/api/v1/institutions/{institutionId}/cases`. Every member may use these endpoints
(`institution.case.report`); what each person finds differs.

**Who sees which cases**

| Person | Sees |
|---|---|
| Anyone | The cases they reported |
| Department Manager (`institution.case.view-department`) | Also every case of the department they are placed in |
| IT Officer, Institution Administrator (`institution.case.view-all`) | Every case in the institution |

A case a person may not see answers `404 case.not-found`, exactly as if it did not exist.

| Method and path | Purpose |
|---|---|
| `POST /` | Report a case. Body: `type` (`SERVICE_REQUEST` or `EQUIPMENT_REPAIR`), `category`, `title`, `description`; optional `priority` (default `NORMAL`), `equipmentDescription`, `equipmentIdentifier`, `assetId`, `departmentId`, `locationId`. If no department or location is given, the reporter's own is used. |
| `GET /?status=&open=&type=&category=&priority=&departmentId=&locationId=&assetId=&mine=&q=&page=&size=&sort=` | List the cases the caller may see, newest first. `open=true` leaves out the closed and cancelled ones (a resolved case still counts as open: it has not been closed yet). `mine=true` narrows to cases the caller reported; `q` matches text in the title or case number. Sortable by `createdAt`, `updatedAt`, `caseNumber`, `status`. |
| `GET /{id}` | Get one case. |
| `PUT /{id}` | Correct the details. Needs `version`. |

- **Categories:** `COMPUTER`, `PRINTER`, `NETWORK`, `SOFTWARE`, `EMAIL_ACCOUNT`, `OTHER`.
  **Priorities:** `LOW`, `NORMAL`, `HIGH`, `URGENT`.
- **Case numbers** look like `IT-2026-0042`: per institution, in order, starting again each
  year. Two cases reported at the same moment never share a number, and none is skipped.
- **Who may correct a case:** IT staff (`institution.case.manage`) until the case is closed or
  cancelled; the person who reported it until IT staff have started on it
  (`case.change-not-allowed` after that).
- Everything that happens to a case is written to an add-only history.

**Naming the asset a case is about**

A case can name an entry of the asset register instead of describing the equipment in words:
send `assetId` when reporting or correcting it.

- The case then copies the asset's description into `equipmentDescription` and its inventory
  number (or, without one, its serial number) into `equipmentIdentifier`. Whatever was typed in
  those two fields is ignored. The response adds `asset`: `{"id", "assetNumber"}`, or `null`
  for a case that names none.
- The copy is what the register said **at that moment**. Correcting the asset later does not
  rewrite the case; a case is a record of what was reported.
- **Who may name which asset:** those who see the register (`institution.asset.view`) any
  asset; everyone else the equipment they hold; a Department Manager also what was given to
  their department. Any other asset answers `404 asset.not-found`, exactly as if it did not
  exist.
- An asset that was disposed of or withdrawn cannot be named (`409 asset.disposed`,
  `asset.withdrawn`). A case that already names it keeps naming it. Disposal also ends whoever
  held the asset, so to someone who only could name it because they held it, it is now
  `404 asset.not-found`.
- Correcting a case with the same `assetId` keeps the copy as it is. Another `assetId` is
  checked and copied like on a new case. Leaving `assetId` out takes the asset off the case,
  which goes back to the words typed in `equipmentDescription` and `equipmentIdentifier`.
- Equipment that is not in the register is still described in words, as before.
- The list accepts `assetId=<id>`: the cases, among those the caller may see, that name that
  asset.

**Stages**

A service request:

```
REPORTED → IN_PROGRESS ⇄ WAITING
               ↓  ↑         ↓
             RESOLVED ←─────┘
               ↓
             CLOSED
```

Work can pause and resume (`WAITING`), and a `RESOLVED` case can go back to `IN_PROGRESS` if
the fix did not hold. It can be cancelled until it is resolved.

An equipment repair:

```
REPORTED → LETTER_PREPARED → AWAITING_TRANSFER → DISPATCHED → RECEIVED
    └────────────── (repaired on site) ──────────────→ UNDER_INSPECTION
UNDER_INSPECTION → AWAITING_APPROVAL → REPAIRING → RETURNED → CLOSED
```

A repair never moves backwards, and stages that do not apply can be skipped along the arrows
(inspection can lead straight to repair). Three rules follow the equipment itself:

- It can only be `RECEIVED` straight after it was `DISPATCHED`.
- Equipment that was sent away must be `RETURNED` before the case can be `CLOSED`. Equipment
  that never left is closed straight from inspection or repair, and cannot be "returned".
- A repair can be cancelled only until the equipment is dispatched.

Every case response includes `nextStatuses`: the stages that case could move to from where
it is.

| Method and path | Who | Purpose |
|---|---|---|
| `POST /{id}/status` | IT staff (`institution.case.manage`) | Body: `{"status", "note", "resolution"}`. Moves the case to another stage. `resolution` is required to reach `RESOLVED` or `CLOSED` unless one was already given; `note` is required to cancel. The reporter may also use this to withdraw (cancel) their own case while it is still `REPORTED`. |
| `POST /{id}/approval` | `institution.case.approve` | Body: `{"approved": true or false, "note"}`. Decides a case that is `AWAITING_APPROVAL`. Approving moves it to `REPAIRING`. Refusing needs a `note` and sends dispatched equipment back (`RETURNED`) or closes a case whose equipment never left. |
| `PUT /{id}/assignee` | IT staff | Body: `{"membershipId"}`. Gives the case to an active member of IT staff; leave it out to unassign. |

- A case that is `AWAITING_APPROVAL` cannot be moved with `/status` at all, even by IT
  staff: the decision belongs to someone who may approve. A Department Manager decides the
  cases of their own department; an Institution Administrator any case.
- Whoever first moves a case out of `REPORTED` becomes responsible for it, unless it was
  already given to someone.
- The list accepts `assignedTo=<membershipId>` and `unassigned=true`.

More error codes: `case.invalid-status-transition`, `case.resolution-required`,
`case.reason-required`, `case.awaiting-approval`, `case.not-awaiting-approval`,
`case.approval-not-allowed`, `case.assignee-not-eligible`.

**Comments, the next action and the timeline**

| Method and path | Who | Purpose |
|---|---|---|
| `POST /{id}/comments` | Anyone who can see the case | Body: `{"text"}` (up to 4000 characters). Adds a comment and returns it as a timeline entry with `201`. Allowed at every stage, including after the case is closed or cancelled. |
| `PUT /{id}/next-action` | IT staff | Body: `{"nextAction"}` (up to 300 characters). A short note of what has to happen next, shown on the case as `nextAction`; leave it out to clear it. |
| `GET /{id}/timeline?page=&size=&sort=` | Anyone who can see the case | Everything that has happened to the case, oldest first. `sort=occurredAt,desc` gives newest first; nothing else can be sorted on. Default `size` is 50. |
| `GET /{id}/incident` | Anyone who can see the case | The incident the case is part of, in short: `id`, `incidentNumber`, `status`, `category`, `severity`, `major`, `title`, `startedAt`, `restoredAt`, `locations`. `204` when the case is part of none. A case stays part of its incident after the incident is resolved or closed. |

A timeline entry:

```json
{
  "id": "…",
  "type": "STATUS_CHANGED",
  "actor": { "membershipId": "…", "displayName": "Nimal Jayasuriya" },
  "occurredAt": "2026-12-16T09:41:07.120394Z",
  "fromStatus": "REPORTED",
  "toStatus": "UNDER_INSPECTION",
  "fromAssignee": null,
  "toAssignee": null,
  "note": "Inspecting on site this afternoon"
}
```

| `type` | What is filled in besides `actor` and `occurredAt` |
|---|---|
| `REPORTED` | `toStatus` |
| `DETAILS_CHANGED` | nothing more |
| `STATUS_CHANGED` | `fromStatus`, `toStatus`; `note` holds what was written about the move, or the resolution |
| `ASSIGNED` | `fromAssignee`, `toAssignee` (either may be `null`) |
| `NEXT_ACTION_CHANGED` | `note` holds the new next action, or `null` if it was cleared |
| `COMMENT` | `note` holds the comment |
| `LETTER_LINKED`, `LETTER_UNLINKED`, `LETTER_SENT`, `LETTER_WITHDRAWN` | `note` describes the letter and what happened to it, for example `OUT-2026-0012 (BOR/IT/2026/118): Send the computer to Head Office for inspection. Sent on 2026-11-19 (POST).` Written by the correspondence register. |
| `TRANSFER_LINKED`, `TRANSFER_UNLINKED`, `TRANSFER_DISPATCHED`, `TRANSFER_RECEIVED`, `TRANSFER_CORRECTED`, `TRANSFER_CANCELLED`, `TRANSFER_WITHDRAWN` | `note` describes the equipment transfer and what happened to it, for example `TR-2026-0015: Desktop computer, Dell OptiPlex 3080 (BOR/INV/2021/0456). Dispatched on 2026-12-18 from Polonnaruwa Rehabilitation Centre to Head Office, handed over by K. Perera, carried by S. Bandara (driver).` Written by the transfers module. A return is told with the same types, in its own words (`Sent back on …`, `Arrived back on …`). A dispatch or receipt that moves the case is followed by a `STATUS_CHANGED` entry whose note begins `Followed the transfer.` |
| `INCIDENT_LINKED`, `INCIDENT_UNLINKED`, `INCIDENT_MITIGATED`, `INCIDENT_RESOLVED`, `INCIDENT_REOPENED`, `INCIDENT_WITHDRAWN` | `note` names the incident the case is part of and what happened to it, for example `INC-2026-0003: Network down at Polonnaruwa. Things work again for now. Use the spare switch in room 4.` Written by the incidents module. The workaround or the resolution is quoted, up to 1000 characters. None of these moves the case. |
| `PROCUREMENT_SUBMITTED`, `PROCUREMENT_RETURNED`, `PROCUREMENT_APPROVED`, `PROCUREMENT_REJECTED`, `PROCUREMENT_ORDERED`, `PROCUREMENT_RECEIVED`, `PROCUREMENT_CANCELLED` | `note` names the procurement request that came from the case and what happened to it, for example `PR-2026-0003: Replacement power supply (estimated Rs 12,500.00)` or `PR-2026-0003: Replacement power supply. Approved, to be bought from Lanka Computers for Rs 12,500.00`. Written by the procurement module, from the moment the request is handed in. None of these moves the case. |

- Whoever can see a case sees its whole timeline; there are no private comments.
- A comment changes nothing about the case itself, not even its `version`.
- The next action is cleared by itself when the case is closed or cancelled, and cannot be
  set after that (`case.finished`).
- Entries are only ever added. Nothing in a timeline can be edited or removed.

Error codes: `case.not-found`, `case.stale-version`, `case.change-not-allowed`,
`case.finished`.

## Letters

The correspondence register, under `/api/v1/institutions/{institutionId}/letters`. CivicDesk
records that a letter exists and follows what happens to it. It does not write letters or
replace the official letter process.

IT Officers and Institution Administrators see the register (`institution.correspondence.view`)
and keep it (`institution.correspondence.manage`). Other members get `403`.

| Method and path | Needs | Purpose |
|---|---|---|
| `POST /` | manage | Enter a letter. Body: `direction` (`INCOMING` or `OUTGOING`), `subject`, `letterDate`, `correspondent`; optional `referenceNumber`, `summary`; for an incoming letter also `receivedOn` (required) and `deliveryMethod`. |
| `GET /?direction=&status=&datedFrom=&datedTo=&q=&page=&size=&sort=` | view | List the register, most recently entered first. `datedFrom` and `datedTo` narrow by letter date; `q` matches text in the subject, either number, or the correspondent. Sortable by `createdAt`, `letterDate`, `registerNumber`. |
| `GET /{id}` | view | Get one entry. |
| `PUT /{id}` | manage | Correct an entry. Same body as `POST` without `direction`, plus `version`. |
| `GET /{id}/history?page=&size=&sort=` | view | Everything that happened to the entry, oldest first (`sort=occurredAt,desc` for newest first). Default `size` is 50. |

- **Two numbers.** `referenceNumber` is the official reference written on the letter, such as
  `BOR/IT/2026/118`. It is typed in, never generated, and several letters may share one.
  `registerNumber` is CivicDesk's own entry number, such as `IN-2026-0007` or `OUT-2026-0012`:
  per institution, separately for each direction, in order, starting again each year. Two
  letters entered at the same moment never share a number, and none is skipped.
- **`correspondent`** is who the letter is from (incoming) or to (outgoing), in words.
- **Status.** An incoming letter is `RECEIVED`. An outgoing letter starts as `PREPARED` and
  becomes `SENT`. Either can be `WITHDRAWN` if it was entered by mistake.
- **What each kind needs.** An outgoing letter needs its `referenceNumber`
  (`letter.reference-required`) and has no `receivedOn` or `deliveryMethod`
  (`letter.incoming-only-detail`). An incoming letter needs `receivedOn`
  (`letter.received-date-required`) and cannot be dated or received in the future
  (`letter.date-in-future`). An outgoing letter being prepared may be dated ahead.
- **Delivery methods:** `POST`, `BY_HAND`, `EMAIL`, `FAX`, `OTHER`.
- **Corrections are recorded.** A correction adds a `DETAILS_CHANGED` entry to the history
  whose `note` lists each changed detail with its old and new value, for example
  `Reference number: PRC/ADM/2026/45 → PRC/ADM/2026/54`. Sending the same details again
  changes nothing and records nothing.
- A history entry is `{ "id", "type", "actor": { "membershipId", "displayName" }, "occurredAt", "note" }`.
  Entries are only ever added.

**Sending, withdrawing and linking to cases**

| Method and path | Needs | Purpose |
|---|---|---|
| `PUT /{id}/dispatch` | manage | Body: `{"sentOn", "deliveryMethod"}`. Records how and when an outgoing letter left. The first time, this marks the letter `SENT`. After that it corrects what was recorded. |
| `POST /{id}/withdraw` | manage | Body: `{"reason"}`. Marks an entry as made by mistake. It becomes `WITHDRAWN`, stays in the register, and nothing more can be done to it (`letter.withdrawn`). |
| `PUT /{id}/cases/{caseId}` | manage | Links the letter to a case. Doing it twice changes nothing. |
| `DELETE /{id}/cases/{caseId}` | manage | Takes the link off again (`letter.case-not-linked` if there is none). The link is kept on record as removed. |

- A letter can be linked to several cases and a case to several letters, finished cases
  included. Every letter response lists its `cases` as `{ "id", "caseNumber", "title", "status" }`.
- A letter cannot leave in the future (`letter.date-in-future`) or before the date written on
  it (`letter.sent-before-dated`). Only an outgoing letter is sent (`letter.not-outgoing`).
- **The case is told.** Linking, unlinking, sending and withdrawing each add an entry to the
  timeline of every case concerned (`LETTER_LINKED`, `LETTER_UNLINKED`, `LETTER_SENT`,
  `LETTER_WITHDRAWN`). A corrected sent date adds a second `LETTER_SENT` entry saying so, since
  the first cannot be altered.
- History types added: `SENT`, `WITHDRAWN`, `CASE_LINKED`, `CASE_UNLINKED`.

**The letters of a case**

`GET /api/v1/institutions/{institutionId}/cases/{caseId}/letters` is open to anyone who can
see the case (otherwise `404 case.not-found`). It returns the letters linked to the case,
oldest letter first, with the basic facts only:

```json
[
  {
    "id": "…",
    "registerNumber": "OUT-2026-0012",
    "direction": "OUTGOING",
    "status": "SENT",
    "referenceNumber": "BOR/IT/2026/118",
    "subject": "Send the computer to Head Office for inspection",
    "letterDate": "2026-11-19",
    "correspondent": "Officer in Charge, Polonnaruwa Rehabilitation Centre",
    "receivedOn": null,
    "sentOn": "2026-11-19"
  }
]
```

The summary, who entered the letter, how it was delivered and its history are not shown here.
A withdrawn letter stays in the list, marked `WITHDRAWN`.

**Scanned copies**

The scanned copy of a letter, or several, under
`/api/v1/institutions/{institutionId}/letters/{letterId}/files`. The same people see and keep
the files as see and keep the register. Staff and department managers, who see a letter's
basic facts when it is linked to their case, do not reach its files.

| Method and path | Needs | Purpose |
|---|---|---|
| `POST /` | manage | Attach a file. Sent as `multipart/form-data` with one part named `file`. Answers `201` with the file's details. |
| `GET /` | view | List the letter's files in the order they were attached. Withdrawn files are included and marked. Not paged. |
| `GET /{fileId}/content` | view | Download the file. |
| `POST /{fileId}/withdraw` | manage | Body: `{"reason"}`. Marks a file as attached by mistake. |

```json
{
  "id": "…",
  "fileName": "PRC-ADM-2026-45.pdf",
  "contentType": "application/pdf",
  "sizeBytes": 248112,
  "sha256": "904636248025ad20fb9c6bd8b700179a2a42edb5df3636e926c7e09055ee3f75",
  "uploadedBy": { "membershipId": "…", "displayName": "Nimal Perera" },
  "uploadedAt": "2026-12-19T04:30:00Z",
  "withdrawn": false,
  "withdrawnReason": null,
  "withdrawnBy": null,
  "withdrawnAt": null
}
```

- **What is accepted:** PDF, JPEG and PNG, from one byte up to 10 MB. Anything else is
  refused with `400 file.type-not-allowed`, an empty file with `400 file.empty`, and a bigger
  one with `413 file.too-large`.
- **The content decides what a file is.** The server looks at how the file begins and ignores
  the name and content type the client sent. A PNG uploaded as `page.pdf` is stored as
  `image/png` and named `page.png`.
- **The name is tidied.** Only the last part of a path is kept, invisible characters are
  dropped, characters a file system gives meaning to become `_`, and the ending is made to
  match the kind of file. Names in Sinhala and Tamil are kept as written.
- **Downloads** always come as `Content-Disposition: attachment` with the stored content type,
  the exact bytes that were uploaded, and are not to be cached. `sha256` is the fingerprint of
  those bytes, for checking a downloaded copy.
- **Limits per letter.** At most 20 files at a time, not counting withdrawn ones
  (`409 letter.too-many-files`), and the same file only once
  (`409 letter.file-already-attached`).
- **Withdrawing.** A withdrawn file stays in the list with who withdrew it, when and why, and
  can no longer be downloaded (`409 letter.file-withdrawn`). The same file may be attached
  again afterwards.
- **A withdrawn letter** keeps its files readable, but none can be added or withdrawn
  (`409 letter.withdrawn`).
- A file belongs to one letter. Asked for under another letter it is `404 letter.file-not-found`.
- Every letter response carries `fileCount`, the number of files not withdrawn.
- History types added: `FILE_ADDED` (note: `scan.pdf (PDF, 242 KB)`) and `FILE_WITHDRAWN`
  (note: the file's name and the reason). The timelines of linked cases are not told about files.
- If the file storage cannot be reached the answer is `503 storage.unavailable`, and nothing
  is recorded.
- Where a file is kept in the storage is never part of any response.

Error codes: `letter.not-found`, `letter.stale-version`, `letter.file-not-found`, and those
named above.

## Equipment transfers

Under `/api/v1/institutions/{institutionId}/transfers`. A transfer is one piece of equipment
moving from one place to another, such as a broken computer sent from a centre to Head Office
for inspection.

IT Officers and Institution Administrators see transfers (`institution.transfer.view`) and
look after them (`institution.transfer.manage`). Other members get `403`, except for the one
view described under "Transfers of a case" below.

| Method and path | Needs | Purpose |
|---|---|---|
| `POST /` | manage | Ask for a transfer. Body: `reason`, `from`, `to`; `itemDescription` unless an asset or the case supplies it; optional `itemIdentifier`, `accessories`, `caseId`, `assetId`. |
| `GET /?status=&locationId=&caseId=&assetId=&q=&page=&size=&sort=` | view | List transfers, most recently requested first. `locationId` matches a location at either end; `caseId` gives the transfers of one case; `assetId` those that name one asset; `q` matches text in the transfer number, the item, its serial or inventory number, or an outside place. Sortable by `createdAt`, `transferNumber`. |
| `GET /{id}` | view | Get one transfer, with where the item is now. |
| `PUT /{id}` | manage | Correct a transfer. Body: `itemDescription`, `reason`, `from`, `to`, `version`; optional `itemIdentifier`, `accessories`, `assetId`. |
| `PUT /{id}/dispatch` | manage | Record that the item has left. Body: `dispatchedOn`, `handedOverBy`; optional `carriedBy`, `note`. Sent again later, it corrects what was recorded. |
| `PUT /{id}/receipt` | manage | Record that the item has arrived. Body: `receivedOn`, `receivedBy`; optional `note`; for a return, optional `handedBackTo`. Sent again later, it corrects what was recorded. |
| `POST /{id}/return` | manage | Ask for the item to be sent back. Body: `reason`; optional `accessories`. Answers `201` with the new transfer, the return. |
| `POST /{id}/cancel` | manage | Call the transfer off before the item has left. Body: `{"reason"}`. |
| `POST /{id}/withdraw` | manage | Mark the transfer as entered by mistake, at any stage. Body: `{"reason"}`. |
| `PUT /{id}/case/{caseId}` | manage | Say which case the transfer belongs to. No body. |
| `DELETE /{id}/case` | manage | Take the transfer off its case again. |
| `GET /{id}/history?page=&size=&sort=` | view | Everything that happened to the transfer, oldest first (`sort=occurredAt,desc` for newest first). Default `size` is 50. |

```json
{
  "id": "…",
  "transferNumber": "TR-2026-0015",
  "status": "RECEIVED",
  "itemDescription": "Desktop computer, Dell OptiPlex 3080",
  "itemIdentifier": "BOR/INV/2021/0456",
  "asset": { "id": "…", "assetNumber": "AST-0042" },
  "accessories": "Power cable and keyboard",
  "reason": "For inspection at Head Office, as asked in letter BOR/IT/2026/118.",
  "from": { "locationId": "…", "code": "POL", "name": "Polonnaruwa Rehabilitation Centre", "outside": false },
  "to": { "locationId": "…", "code": "HO", "name": "Head Office", "outside": false },
  "requestedBy": { "membershipId": "…", "displayName": "Nimal Silva" },
  "dispatch": { "dispatchedOn": "2026-12-18", "handedOverBy": "K. Perera", "carriedBy": "S. Bandara (driver)", "note": "Screen cracked at one corner" },
  "receipt": { "receivedOn": "2026-12-19", "receivedBy": "N. Silva", "handedBackTo": null, "note": null },
  "closedReason": null,
  "linkedCase": { "id": "…", "caseNumber": "IT-2026-0042", "title": "Desktop computer will not start", "status": "RECEIVED" },
  "returnOf": null,
  "returnTransfer": { "id": "…", "transferNumber": "TR-2026-0021", "status": "REQUESTED" },
  "whereabouts": {
    "state": "AT_DESTINATION",
    "place": { "locationId": "…", "code": "HO", "name": "Head Office", "outside": false },
    "heldBy": "N. Silva",
    "since": "2026-12-19",
    "summary": "At Head Office since 2026-12-19, received by N. Silva."
  },
  "fileCount": 1,
  "version": 2,
  "createdAt": "2026-12-17T04:30:00Z",
  "updatedAt": "2026-12-19T09:10:00Z"
}
```

**What a transfer says**

- **The item is described in words**: `itemDescription`, its serial or inventory number in
  `itemIdentifier`, and what travels with it in `accessories`. One item per transfer. A
  transfer can also name the asset it carries; see "Transfers and assets" below.
- **Each end of the journey is named exactly one way** in the request: `{"locationId": "…"}`
  for one of the institution's locations, or `{"place": "ABC Computers, Colombo 03"}` for an
  outside place in words. Both or neither is `400 transfer.place-invalid`.
- **Journeys that make no sense are refused:** both ends outside the institution
  (`400 transfer.both-outside`), or both ends the same location (`400 transfer.same-place`).
- A location must exist in the institution (`404 location.not-found`) and still be in use
  (`409 location.inactive`). A location that goes out of use later stays on the transfers
  that already name it.
- **`transferNumber`** is given by CivicDesk: per institution, in order, starting again each
  year. Two transfers asked for at the same moment never share a number, and none is skipped.

**Stages**

```
REQUESTED ─► DISPATCHED ─► RECEIVED
    │
    └─► CANCELLED            (any of the first three) ─► WITHDRAWN
```

- **`REQUESTED`**: the move has been asked for; the item is still where it was.
- **`DISPATCHED`**: set by the first `PUT /{id}/dispatch`. `dispatchedOn` cannot be in the
  future (`400 transfer.date-in-future`). `handedOverBy` and `carriedBy` are names in words,
  because the people who hand over and carry equipment are often not users of CivicDesk; who
  recorded it is in the history.
- **`RECEIVED`**: set by the first `PUT /{id}/receipt`. Only an item that has left can arrive
  (`409 transfer.not-dispatched`), not in the future, and not before the day it left
  (`409 transfer.received-before-dispatched`).
- **`CANCELLED`**: called off with a reason while still `REQUESTED`. Once the item has left,
  the transfer has to be followed to its end (`409 transfer.already-dispatched`).
- **`WITHDRAWN`**: entered by mistake. Possible at any of the first three stages. The transfer
  keeps what it said and its number, which is not reused.
- A cancelled or withdrawn transfer stays on record with `closedReason`, and nothing more can
  be done to it (`409 transfer.cancelled`, `409 transfer.withdrawn`).

**Corrections**

- `PUT /{id}` corrects what the transfer says and adds a `DETAILS_CHANGED` entry to the history
  whose `note` lists each changed detail with its old and new value, for example
  `From: Polonnaruwa Rehabilitation Centre → Kandy District Office`. Sending the same details
  again changes nothing and records nothing.
- **Once the item has left, its route is a fact.** `from` and `to` can no longer be changed
  (`409 transfer.route-fixed`); the item, its number, the accessories and the reason still can.
  A transfer with the wrong route is withdrawn and entered again. The asset it names is fixed
  from then on too (`409 transfer.asset-fixed`).
- Sending `dispatch` or `receipt` again corrects what was recorded. The history gets a
  `DETAILS_CHANGED` entry such as `Dispatch corrected. Dispatched on: 2026-12-17 → 2026-12-18`.
  A correction cannot make the item arrive before it left.

**Where the item is**

`whereabouts` is worked out from what the transfer says; nothing is stored for it.

| Transfer | `state` | `place` | `heldBy` | `since` |
|---|---|---|---|---|
| `REQUESTED`, `CANCELLED` | `AT_ORIGIN` | `from` | - | - |
| `DISPATCHED` | `IN_TRANSIT` | - | `carriedBy`, if given | `dispatchedOn` |
| `RECEIVED` | `AT_DESTINATION` | `to` | `handedBackTo` if given, otherwise `receivedBy` | `receivedOn` |
| `RECEIVED`, and its return has left | `RETURNING` | - | the return's `carriedBy` | the return's `dispatchedOn` |
| `RECEIVED`, and its return has arrived | `RETURNED` | the return's `to` | as for the return | the return's `receivedOn` |
| `WITHDRAWN` | `whereabouts` is `null` | | | |

`summary` says the same in one sentence, for example
`Sent back with TR-2026-0021. On its way from Head Office to Polonnaruwa Rehabilitation Centre since 2026-12-22, carried by S. Bandara (driver).`
A transfer knows about its own journey and about the return that undoes it. An item that was
sent somewhere else by an unrelated transfer is described by that other transfer.

**Sending an item back**

- `POST /{id}/return` asks for the item of a `RECEIVED` transfer to go back. The answer is a
  **new transfer**, the return: the same item, the route turned round, the next transfer
  number, stage `REQUESTED`, and the same case if the first transfer belongs to one.
  `accessories` says what travels back; left out, it is what came.
- The two transfers name each other: the return carries `returnOf`, the first transfer carries
  `returnTransfer`, each `{ "id", "transferNumber", "status" }`. Both are `null` on a transfer
  that has nothing to do with a return.
- **Only an item that has arrived can be sent back** (`409 transfer.not-received`), and **once
  at a time** (`409 transfer.return-exists`). A return that was cancelled or withdrawn no
  longer counts, so another can be asked for.
- **A return is not sent back again** (`409 transfer.is-return`). Sending the item out a second
  time is an ordinary new transfer.
- The place the item goes back to must still be in use (`409 location.inactive`).
- **A return always goes back the way the item came.** Its `from` and `to` cannot be changed at
  any stage (`409 transfer.route-fixed`); the item, the accessories and the reason can.
- From there the return is dispatched, received, cancelled or withdrawn like any transfer. It
  cannot leave before the item arrived (`409 transfer.return-before-arrival`), and neither
  journey can later be corrected so that they overlap.
- **Handing back.** The receipt of a return may name `handedBackTo`: the person the item was
  given back to, such as the officer who uses the computer. It can be given when the receipt
  is recorded or added later by sending the receipt again. On a transfer that is not a return
  it is refused (`400 transfer.not-a-return`).
- A transfer whose item is being sent back cannot be withdrawn while that return stands
  (`409 transfer.has-return`). Withdraw the return first if both were entered by mistake.

**Transfers and cases**

- A transfer belongs to at most one case, chosen with `caseId` when asking for it or with
  `PUT /{id}/case/{caseId}` later. The case must be one the caller can see
  (`404 case.not-found`). Linking to the same case again changes nothing; linking while it
  belongs to another case is `409 transfer.already-linked`. `DELETE /{id}/case` on a transfer
  without a case is `404 transfer.case-not-linked`.
- **The item can come from the case.** With `caseId` and no `itemDescription`, the case's own
  equipment description is used, and its serial or inventory number too unless the request
  gives one. Without either there is nothing to go by: `400 transfer.item-required`. If the
  case names an asset, the transfer names that asset too and describes it as the register
  does now; if that asset has since been disposed of or withdrawn, the transfer takes only the
  case's words.
- **The case's timeline is told** what happens to the transfer: `TRANSFER_LINKED`,
  `TRANSFER_UNLINKED`, `TRANSFER_DISPATCHED`, `TRANSFER_RECEIVED`, `TRANSFER_CORRECTED`,
  `TRANSFER_CANCELLED`, `TRANSFER_WITHDRAWN`. The entry describes the transfer in words.
  Corrections of the item or the reason are not passed on.
- **The case follows its equipment.** Recording the dispatch moves the case to `DISPATCHED`,
  and recording the receipt moves it to `RECEIVED`, but only when that is a move the case
  could make by hand at that moment (for a repair: from `AWAITING_TRANSFER`, and from
  `DISPATCHED`). The move appears on the timeline as an ordinary `STATUS_CHANGED` entry whose
  note begins `Followed the transfer.` In every other situation the case is told and left
  where it is: nothing is refused, and a case is never moved backwards or past a stage.
- **The way back.** A return belongs to the same case as the transfer it undoes, and the
  timeline is told with the same entry types: `TRANSFER_LINKED` when it is asked for,
  `TRANSFER_DISPATCHED` (`Sent back on …`) and `TRANSFER_RECEIVED` (`Arrived back on … at …,
  received by …, handed back to …`). A return leaving never moves the case. A return arriving
  moves the case to `RETURNED` when that is its next step: the case is at `UNDER_INSPECTION` or
  `REPAIRING` and its equipment was recorded as dispatched earlier. A case still at `RECEIVED`,
  one waiting for approval, or one whose equipment never left by its own stages, is told and
  left where it is.
- Linking alone never moves a case, and neither does a correction. Cancelling or withdrawing
  a transfer does not move the case back; IT staff put the case right by hand.

**Transfers and assets**

- **A transfer can name the asset it carries** with `assetId`, when asking for it or with
  `PUT /{id}` afterwards. It then copies the asset's description into `itemDescription` and
  its inventory number (or, without one, its serial number) into `itemIdentifier`, whatever
  was typed there, and the response carries `asset`: `{"id", "assetNumber"}`. The copy is what
  the register said at that moment and is not rewritten later. An item that is not in the
  register is described in words, as before, and `asset` is `null`.
- The asset must be one the caller may name (`404 asset.not-found` otherwise) and must not
  have been disposed of or withdrawn (`409 asset.disposed`, `asset.withdrawn`); the rules are
  those of cases, under "Naming the asset a case is about".
- **Until the item leaves, the asset can be changed or taken off** with `PUT /{id}`: another
  `assetId`, or none to go back to words. The history notes it, for example
  `Asset: AST-0042 → (none)`. **Once the item has left, the asset is a fact**
  (`409 transfer.asset-fixed`), because the register has been following it. A return always
  carries the asset of the transfer it undoes.
- **The asset follows its transfer.** The first `PUT /{id}/dispatch` tells the register the
  asset has left; the first `PUT /{id}/receipt` that it has arrived. What the register makes
  of that is described under "Where an asset is while it travels" in the Assets section.
  Corrections of a dispatch or receipt are not passed on.
- Withdrawing a transfer whose item had left tells the register too. Cancelling one does not
  need to: its item never left.
- The list accepts `assetId=<id>`: every transfer that names that asset.

**Transfers of a case**

`GET /api/v1/institutions/{institutionId}/cases/{caseId}/transfers` is open to anyone who can
see the case (someone who cannot gets `404 case.not-found`). It returns a plain list, in the
order the transfers were asked for, with only the basic facts of each:

```json
[{
  "id": "…", "transferNumber": "TR-2026-0015", "status": "DISPATCHED",
  "itemDescription": "Desktop computer, Dell OptiPlex 3080", "itemIdentifier": "BOR/INV/2021/0456",
  "asset": { "id": "…", "assetNumber": "AST-0042" },
  "from": { "…": "…" }, "to": { "…": "…" },
  "dispatchedOn": "2026-12-18", "receivedOn": null,
  "returnOf": null,
  "whereabouts": { "state": "IN_TRANSIT", "place": null, "heldBy": "S. Bandara (driver)", "since": "2026-12-18", "summary": "…" }
}]
```

A return is in the list as a transfer of its own, with `returnOf` naming the transfer it
undoes. The reason, the notes, who asked for the transfer, its files and its history stay with
those who look after transfers. Withdrawn transfers are listed too, marked as such.

A history entry is `{ "id", "type", "actor": { "membershipId", "displayName" }, "occurredAt", "note" }`,
with `type` one of `REQUESTED`, `DETAILS_CHANGED`, `DISPATCHED`, `RECEIVED`, `CANCELLED`,
`WITHDRAWN`, `CASE_LINKED`, `CASE_UNLINKED`, `RETURN_REQUESTED`, `FILE_ADDED`,
`FILE_WITHDRAWN`. Entries are only ever added. A return's first entry is `REQUESTED` with the
note `Return of TR-2026-0015`; the transfer it undoes gets `RETURN_REQUESTED` with the
return's number.

**Scans of a transfer**

The signed handover note, or any other paper that travelled with the item, under
`/api/v1/institutions/{institutionId}/transfers/{transferId}/files`. A return has files of its
own. The same people see and keep the files as see and look after transfers.

| Method and path | Needs | Purpose |
|---|---|---|
| `POST /` | manage | Attach a file. Sent as `multipart/form-data` with one part named `file`. Answers `201` with the file's details. |
| `GET /` | view | List the transfer's files in the order they were attached. Withdrawn files are included and marked. Not paged. |
| `GET /{fileId}/content` | view | Download the file. |
| `POST /{fileId}/withdraw` | manage | Body: `{"reason"}`. Marks a file as attached by mistake. |

These files follow **exactly the rules of a letter's scanned copies**, described under
"Scanned copies" above: PDF, JPEG and PNG up to 10 MB, the content deciding what a file is, the
tidied name, downloads as attachments, the `sha256` fingerprint, withdrawing in place of
deleting, and `503 storage.unavailable` with nothing recorded when the storage cannot be
reached. The response has the same shape. What differs is only the names:

- At most 20 files per transfer at a time (`409 transfer.too-many-files`), the same file only
  once (`409 transfer.file-already-attached`), and a withdrawn file is no longer handed out
  (`409 transfer.file-withdrawn`).
- A cancelled or withdrawn transfer keeps its files readable, but none can be added or
  withdrawn (`409 transfer.cancelled`, `409 transfer.withdrawn`).
- A file belongs to one transfer. Asked for under another it is `404 transfer.file-not-found`.
- Every transfer response carries `fileCount`, the number of files not withdrawn.
- The history gets `FILE_ADDED` and `FILE_WITHDRAWN`. The timelines of cases are not told
  about files.

Error codes: `transfer.not-found`, `transfer.stale-version`, `transfer.file-not-found`, and
those named above.

## Assets

Under `/api/v1/institutions/{institutionId}/assets`. The asset register holds the institution's
IT equipment, one entry per piece: what it is, how the institution identifies it, where it is
kept, who holds it, what state it is in, when and from whom it was bought, and how it left.

IT Officers, Asset Managers and Institution Administrators see the register
(`institution.asset.view`) and keep it (`institution.asset.manage`). Other members get `403`
on the register, but every member sees the equipment they hold themselves
(`institution.asset.view-own`), and a Department Manager sees what their department has
(`institution.asset.view-department`).

| Method and path | Needs | Purpose |
|---|---|---|
| `POST /` | manage | Enter an asset. Body: `category`, `description`, `locationId`; optional `inventoryNumber`, `serialNumber`, `status`, `condition`, `purchasedOn`, `supplier`, `purchaseCost`, `purchaseReference`, `warrantyUntil`, `notes`. |
| `GET /?status=&inRegister=&category=&condition=&locationId=&warranty=&holderMembershipId=&departmentId=&assigned=&q=&page=&size=&sort=` | view | List assets, most recently entered first. `inRegister=true` leaves out what was disposed of and the entries withdrawn as mistakes: what the institution has now. `q` matches text in the asset number, the description, the inventory or serial number, the supplier, the purchase reference, or the name of a current holder who is not a member. Sortable by `createdAt`, `assetNumber`, `description`, `purchasedOn`, `warrantyUntil`. |
| `GET /mine` | view-own | The equipment the caller holds now, by asset number. A plain list. |
| `GET /department?page=&size=` | view-department | The equipment given out to the caller's own department, most recently given first. |
| `GET /{id}` | view | Get one asset. |
| `PUT /{id}` | manage | Correct what the entry says. Body: `category`, `description`, `version`; optional `inventoryNumber`, `serialNumber`, `purchasedOn`, `supplier`, `purchaseCost`, `purchaseReference`, `warrantyUntil`, `notes`. |
| `PUT /{id}/assignment` | manage | Give the asset to a person, a department or both. Body: at least one of `holderMembershipId`, `holderName`, `departmentId`; optional `assignedOn`, `note`. |
| `POST /{id}/unassign` | manage | Take the asset back. Body: optional `endedOn`, `note` (send `{}` for neither). |
| `GET /{id}/assignments` | view | Everyone who has held the asset, the latest first. A plain list. |
| `PUT /{id}/location` | manage | Say where the asset is kept now. Body: `locationId`; optional `note`. |
| `PUT /{id}/status` | manage | Say what it is used for now. Body: `status`; optional `note`. |
| `PUT /{id}/condition` | manage | Say what state it was found in. Body: `condition`; optional `note`. |
| `POST /{id}/dispose` | manage | Record that the asset has left the institution for good. Body: `disposedOn`, `method`, `reason`; optional `reference`. |
| `POST /{id}/withdraw` | manage | Mark the entry as made by mistake. Body: `{"reason"}`. |
| `POST /{id}/maintenance` | manage | Write down work done on the asset. Body: `performedOn`, `kind`, `description`, `performedBy`; optional `cost`, `caseId`. Answers `201`. |
| `GET /{id}/maintenance?page=&size=` | view | The work written down for the asset, the latest first. Withdrawn records are included and marked. |
| `POST /{id}/maintenance/{recordId}/withdraw` | manage | Mark a maintenance record as entered by mistake. Body: `{"reason"}`. |
| `GET /{id}/service-history` | view | Everything that was done with the asset, the latest first. A plain list. |
| `GET /{id}/history?page=&size=&sort=` | view | Everything that happened to the entry, oldest first (`sort=occurredAt,desc` for newest first). Default `size` is 50. |

```json
{
  "id": "…",
  "assetNumber": "AST-0042",
  "status": "IN_USE",
  "category": "DESKTOP",
  "description": "Dell OptiPlex 3080",
  "inventoryNumber": "BOR/INV/2021/0456",
  "serialNumber": "7XK2M93",
  "condition": "FAIR",
  "location": { "id": "…", "code": "POL", "name": "Polonnaruwa Rehabilitation Centre" },
  "away": null,
  "assignment": {
    "id": "…",
    "holder": { "membershipId": "…", "name": "Sunil Fernando" },
    "department": { "id": "…", "code": "FIN", "name": "Finance Division" },
    "assignedOn": "2026-12-17",
    "assignedBy": { "membershipId": "…", "displayName": "Nimal Silva" },
    "note": "For the new accounts clerk.",
    "endedOn": null,
    "endedBy": null
  },
  "purchasedOn": "2021-03-15",
  "supplier": "Metropolitan Computers (Pvt) Ltd",
  "purchaseCost": 185000.00,
  "purchaseReference": "PO/2021/118",
  "warrantyUntil": "2024-03-14",
  "warrantyState": "EXPIRED",
  "notes": "8 GB RAM, 256 GB SSD",
  "registeredBy": { "membershipId": "…", "displayName": "Nimal Silva" },
  "withdrawnReason": null,
  "disposal": null,
  "version": 1,
  "createdAt": "2026-12-20T04:30:00Z",
  "updatedAt": "2026-12-20T04:30:00Z"
}
```

`assignment` is who holds the asset now, and `null` when nobody does. `disposal` is `null`
until the asset has left; then it is `{ "disposedOn", "method", "reason", "reference" }`.
`away` is `null` unless a transfer has the asset somewhere other than where it is kept; see
"Where an asset is while it travels".

**What an entry says**

- **Two numbers.** `assetNumber` is given by CivicDesk: per institution, in order, never reused,
  and not starting again each year. `inventoryNumber` is the number in the institution's own
  inventory book, typed in as it stands there. It is optional, because not every piece is in
  the book yet.
- **An inventory number names one piece of equipment.** A second asset with the same number,
  however it is typed (capitals or not), is refused with `409 asset.inventory-number-taken`.
  Serial numbers may repeat.
- **`category`** is one of `DESKTOP`, `LAPTOP`, `MONITOR`, `PRINTER`, `SCANNER`, `UPS`,
  `NETWORK_DEVICE`, `SERVER`, `PROJECTOR`, `OTHER`. The list is the same for every institution.
- **`status`** says what the asset is being used for: `IN_USE`, `IN_STORE` (the default) or
  `UNDER_REPAIR`; and, once it is over, `DISPOSED` or `WITHDRAWN`. **`condition`** says what
  state it is in: `GOOD` (the default), `FAIR`, `POOR` or `NOT_WORKING`. The two are separate:
  a computer in store can be in poor condition.
- **`locationId`** is where the asset is kept. The location must exist in the institution
  (`404 location.not-found`) and still be in use (`409 location.inactive`).
- **Purchase details are plain facts**, all optional. `purchaseCost` is in rupees, with at most
  two decimals and not less than zero. `purchasedOn` cannot be in the future
  (`400 asset.date-in-future`).
- **`warrantyUntil`** is the last day of the warranty, and cannot be before `purchasedOn`
  (`400 asset.warranty-before-purchase`). `warrantyState` is worked out each time the asset is
  read: `UNDER_WARRANTY` up to and including that day, `EXPIRED` after it, `NOT_RECORDED` when
  no day was given. `warranty=` in the list filters by it.

**Who holds an asset**

- An asset is held by **a person, a department, or both**. The person is a member
  (`holderMembershipId`) or, for someone who has no account, a name in words (`holderName`),
  never both (`400 asset.holder-ambiguous`). Naming nobody at all is refused
  (`400 asset.holder-required`).
- A newly chosen member must exist (`404 membership.not-found`) and be active
  (`409 asset.holder-not-active`); a newly chosen department must exist
  (`404 department.not-found`) and be in use (`409 department.inactive`). Someone who has since
  left may go on holding what they already have until it is taken back.
- **One holder at a time.** `PUT /{id}/assignment` on an asset that somebody holds passes it
  on: the period before ends on `assignedOn`, and a new one starts that day. Naming the holder
  it already has changes nothing and records nothing.
- `assignedOn` and `endedOn` default to today, cannot be in the future
  (`400 asset.date-in-future`), and a period cannot end before it began
  (`409 asset.ended-before-assigned`).
- `POST /{id}/unassign` on an asset nobody holds is refused (`409 asset.not-assigned`).
- **Status follows.** Giving out an asset that was `IN_STORE` makes it `IN_USE`; taking back
  one that was `IN_USE` makes it `IN_STORE`. An asset `UNDER_REPAIR` stays so either way.
- `GET /{id}/assignments` lists every period, each shaped like `assignment` above; ended ones
  carry `endedOn` and `endedBy`. A period is never edited or removed. One recorded wrongly is
  put right by assigning again.
- In the list, `holderMembershipId=` and `departmentId=` find what a member or a department
  holds now, and `assigned=true` or `assigned=false` what somebody or nobody holds.

**Where it is, what it is used for, what state it is in**

- `PUT /{id}/location` moves the asset to another location of the institution. It says
  nothing about who holds it.
- `PUT /{id}/status` accepts `IN_USE`, `IN_STORE` and `UNDER_REPAIR`. An asset that somebody
  holds cannot be `IN_STORE` (`409 asset.assigned`); take it back first. `IN_USE` without a
  holder is fine: a shared printer, a server. `DISPOSED` and `WITHDRAWN` are refused here
  (`400 asset.status-invalid`), because they have their own requests.
- `PUT /{id}/condition` accepts any condition.
- Each of the three takes an optional `note`, adds one history entry saying what changed (for
  example `In store → Under repair. Power supply failed`), and changes and records nothing when
  the asset already is what it is said to be.

**Where an asset is while it travels**

A transfer that names an asset tells the register when the item leaves and arrives. The
register keeps two things apart: `location`, where the asset is **kept**, and `away`, where it
is **right now** when that is somewhere else.

| What the transfer reports | `away` | `location` |
|---|---|---|
| The item has left | `{"state": "IN_TRANSIT", "place": <where it is going>, "reference": <transfer number>}` | unchanged |
| It arrived at one of the institution's locations | `null` | that location |
| It arrived at an outside place, such as a repair shop | `{"state": "OUTSIDE", "place": <the place in words>, "reference": <transfer number>}` | unchanged |
| A transfer whose item had left was withdrawn as a mistake | `null`, if it was this transfer that had the asset away | unchanged |

- `away` is `null` for an asset that is where it is kept.
- An asset sent to a repair shop still belongs where it was: its `location`, its holder and its
  `status` stay as they are. When the return arrives, `away` is cleared and `location` is the
  place it came back to.
- The history gets `DISPATCHED` (`Left Head Office for Polonnaruwa Rehabilitation Centre with
  TR-2026-0015`), `RECEIVED` (`Arrived at … from … with …`) and `TRANSFER_WITHDRAWN`.
- **The register believes what it is told last.** It does not check that a transfer starts
  where the asset is kept; a register that is out of date should not stop equipment moving.
- **A withdrawn transfer does not move the asset back.** If the item had already arrived, the
  register cannot know where it really is: `location` stays, and the `TRANSFER_WITHDRAWN`
  entry asks whoever keeps the register to check it.
- **Whoever keeps the register has the last word.** `PUT /{id}/location` says where the asset
  is and clears `away`, even for the location it already has (`Back at Head Office (was shown
  as at ABC Computers, Colombo 03 with TR-2026-0015)`).
- An asset that was disposed of or withdrawn is never `away`, and what happens to its
  transfers afterwards is recorded on them only.

**Work done on an asset**

```json
{
  "id": "…",
  "performedOn": "2026-12-18",
  "kind": "REPAIR",
  "description": "Replaced the power supply.",
  "performedBy": "ABC Computers, Colombo 03",
  "cost": 12500.00,
  "linkedCase": { "id": "…", "caseNumber": "IT-2026-0042", "title": "Desktop computer will not start" },
  "recordedBy": { "membershipId": "…", "displayName": "Nimal Silva" },
  "withdrawn": false,
  "withdrawnReason": null,
  "withdrawnBy": null,
  "recordedAt": "2026-12-20T04:30:00Z"
}
```

- **`kind`** is `REPAIR`, `SERVICE`, `UPGRADE` or `INSPECTION`. `description` says what was
  done (up to 2000 characters). `performedBy` says who did it, in words: a person, a unit or a
  company, because they are often not users of CivicDesk.
- `performedOn` cannot be in the future (`400 asset.date-in-future`) or before the asset was
  bought (`409 asset.maintained-before-purchase`). `cost` is in rupees, optional, with at most
  two decimals and not less than zero.
- **`caseId`** says which case the work was done under. It must be a case the writer may see
  (`404 case.not-found`). Once written down, the case's number and title are shown with the
  record to everyone who may see the register; the case itself is not.
- **A record is written once.** It cannot be edited. One entered by mistake is withdrawn with
  a reason and stays listed with `withdrawn`, `withdrawnReason` and `withdrawnBy`; the right
  one is entered again. Withdrawing twice is `409 asset.maintenance-withdrawn`; a record asked
  for under another asset is `404 asset.maintenance-not-found`.
- Work can be written down, or withdrawn, only while the asset is in the register's care
  (`409 asset.disposed`, `asset.withdrawn`). What was written before stays readable.
- The asset's history gets `MAINTENANCE_RECORDED` (`Repair on 2026-12-18 by ABC Computers,
  Colombo 03, under IT-2026-0042`) and `MAINTENANCE_WITHDRAWN`.
- Writing work down does not change the asset's `status` or `condition`. Those stay decisions
  of whoever keeps the register.

**Service history**

`GET /{id}/service-history` gathers everything that was done with one asset, the latest first:

```json
[
  { "kind": "MAINTENANCE", "date": "2026-12-18", "id": "…", "reference": "IT-2026-0042",
    "summary": "Repair by ABC Computers, Colombo 03: Replaced the power supply.", "status": null },
  { "kind": "TRANSFER", "date": "2026-12-17", "id": "…", "reference": "TR-2026-0015",
    "summary": "From Head Office to ABC Computers, Colombo 03. Left on 2026-12-17, arrived on 2026-12-17.", "status": "RECEIVED" },
  { "kind": "CASE", "date": "2026-12-16", "id": "…", "reference": "IT-2026-0042",
    "summary": "Desktop computer will not start", "status": "UNDER_INSPECTION" },
  { "kind": "ASSIGNMENT", "date": "2026-11-02", "id": "…", "reference": null,
    "summary": "Held by Sunil Fernando (Finance Division)", "status": "CURRENT" }
]
```

| `kind` | `date` | `reference` | `status` |
|---|---|---|---|
| `ASSIGNMENT` | the day the asset was given out | - | `CURRENT` or `ENDED` |
| `MAINTENANCE` | the day the work was done | the case it was done under, if any | - |
| `CASE` | the day the case was reported | the case number | the stage the case is at |
| `TRANSFER` | the day the transfer was asked for | the transfer number | the stage the transfer is at |
| `INCIDENT` | the day the disruption began | the incident number | the stage the incident is at |
| `PROBLEM` | the day the problem was written down | the problem number | the stage the problem is at |
| `PROCUREMENT` | the day the request was handed in | the request number | the stage the request is at |

- `id` is the record itself: an assignment, a maintenance record, a case, a transfer, an
  incident, a problem or a procurement request.
- **Nothing is stored for it.** It is read from the records each time, so it always says what
  they say now: a case that moved on shows its new stage.
- Withdrawn maintenance records are left out. Cancelled and withdrawn cases, transfers and
  incidents are listed with that stage, because they did name the asset, and so are problems.
  A procurement request is listed from the moment it is handed in, and stays if it is
  cancelled or rejected afterwards. An asset that was bought under a request lists that
  request as well, as `Bought under this request: …`.
- A long account of the work is cut to 200 characters here; the record has all of it.
- Within one day, what was written down last comes first, so a busy day still reads in order.
- **Who sees it:** everyone who may see the register. It shows a case's number, title and
  stage, a transfer's number, route, stage and days, and the number, title and stage of an
  incident, a problem or a procurement request, also to someone who could not open that
  record itself: where an asset has been is part of its story. Each of them keeps its own
  rules.

**Disposal**

- `POST /{id}/dispose` records that the asset has left for good. `method` is one of
  `CONDEMNED`, `SOLD`, `DONATED`, `TRANSFERRED_OUT`, `LOST`, `OTHER`; `reason` says why, and
  `reference` names the paper that allowed it, such as a board of survey report.
- `disposedOn` cannot be in the future (`400 asset.date-in-future`), before the asset was
  bought (`409 asset.disposed-before-purchase`), or before whoever holds it was given it
  (`409 asset.ended-before-assigned`).
- Whoever held the asset no longer does, from `disposedOn`.
- **Disposal is final.** The entry stays in the register with `status` `DISPOSED` and its
  `disposal`, and nothing more can be done to it (`409 asset.disposed`). Unlike a withdrawn
  entry it keeps its inventory number, because that number named this piece of equipment.

**The equipment one holds**

- `GET /mine` and `GET /department` return a shorter view: `id`, `assetNumber`, `status`,
  `category`, `description`, `inventoryNumber`, `serialNumber`, `condition`, `location`,
  `away`, `holder`, `department`, `assignedOn`. They say nothing about what a piece cost or
  where it was bought, but they do say when a piece has been sent away and where to.
- `GET /mine` lists what was given to the caller as a member. Equipment given to their
  department without their name is not theirs.
- `GET /department` lists what was given out naming the caller's own department, whether or
  not a person was named too. It is empty for a manager who is placed in no department.
  Equipment given to a person without naming the department is not listed.
- Neither opens anything else of the register: `GET /{id}` still needs `view`.

**Corrections and mistakes**

- `PUT /{id}` replaces what the entry says about the piece of equipment and its purchase; a
  detail that is left out is cleared. It adds a `DETAILS_CHANGED` entry to the history whose
  `note` lists each changed detail with its old and new value, for example
  `Purchase cost: 185000.00 → 187500.50`. Sending the same details again changes nothing and
  records nothing.
- `PUT /{id}` does not change `status`, `condition`, the location or the holder. Those are
  things that happen to an asset, not corrections of its description, and have the requests
  above.
- **`WITHDRAWN`**: an entry made by mistake is withdrawn with a reason, not deleted. It stays in
  the register with `withdrawnReason`, keeps its asset number, and nothing more can be done to
  it (`409 asset.withdrawn`). It gives up its inventory number, so the right entry can carry it,
  and whoever was said to hold it no longer does.
- A status of `WITHDRAWN` or `DISPOSED` cannot be chosen when entering an asset
  (`400 asset.status-invalid`).

A history entry is `{ "id", "type", "actor": { "membershipId", "displayName" }, "occurredAt", "note" }`,
with `type` one of `REGISTERED`, `DETAILS_CHANGED`, `ASSIGNED`, `UNASSIGNED`, `MOVED`,
`STATUS_CHANGED`, `CONDITION_CHANGED`, `DISPOSED`, `WITHDRAWN`, `DISPATCHED`, `RECEIVED`,
`TRANSFER_WITHDRAWN`, `MAINTENANCE_RECORDED`, `MAINTENANCE_WITHDRAWN`. Entries are only ever
added.

Error codes: `asset.not-found`, `asset.stale-version`, and those named above.

## Incidents

Under `/api/v1/institutions/{institutionId}/incidents`. An incident is a disruption of IT that
affects many people at once: the network of a centre is down, email does not work, a server
has failed. One person's broken computer stays a case. An incident says what is wrong, how bad
it is, where, since when, who is responsible for putting it right, and which cases are part of
it.

IT Officers and Institution Administrators see incidents in full (`institution.incident.view`)
and handle them (`institution.incident.manage`). Every other member gets `403` on them, but
every member sees in short what is disrupted right now (`institution.incident.view-current`).

| Method and path | Needs | Purpose |
|---|---|---|
| `POST /` | manage | Write down an incident. Body: `title`, `description`, `category`, `severity`; optional `major`, `startedAt`, `locationIds`, `assetId`. Answers `201`. |
| `GET /?status=&open=&category=&severity=&major=&locationId=&assetId=&assignedTo=&q=&page=&size=&sort=` | view | List incidents, most recently written down first. `open=true` narrows to those not yet resolved, `open=false` to the others. `q` matches text in the incident number or the title. Sortable by `createdAt`, `startedAt`, `incidentNumber`. |
| `GET /current` | view-current | What is disrupted right now, in short. A plain list. |
| `GET /{id}` | view | Get one incident. |
| `PUT /{id}` | manage | Correct what the incident says. Body: `title`, `description`, `category`, `severity`, `major`, `startedAt`, `version`; optional `locationIds`, `assetId`. |
| `POST /{id}/status` | manage | Move it to another stage. Body: `status`; optional `note`, `resolution`, `restoredAt`. |
| `PUT /{id}/assignee` | manage | Make someone responsible. Body: `{"membershipId"}`. |
| `POST /{id}/updates` | manage | Add a progress update. Body: `{"text"}` (up to 4000 characters). Answers `201` with the timeline entry. |
| `POST /{id}/withdraw` | manage | Mark the incident as entered by mistake. Body: `{"reason"}`. |
| `GET /{id}/timeline?page=&size=&sort=` | view | Everything that has happened to the incident, oldest first (`sort=occurredAt,desc` for newest first). Default `size` is 50. |
| `GET /{id}/cases` | view | The cases that are part of the incident, in the order they were made part of it. A plain list. |
| `PUT /{id}/cases/{caseId}` | manage | Make a case part of the incident. No body. |
| `DELETE /{id}/cases/{caseId}` | manage | Take a case off the incident again. |

```json
{
  "id": "…",
  "incidentNumber": "INC-2026-0003",
  "status": "MITIGATED",
  "category": "NETWORK",
  "severity": "CRITICAL",
  "major": true,
  "title": "Network down at Polonnaruwa",
  "description": "Nobody at the centre can reach the file server or the internet.",
  "startedAt": "2026-12-20T03:10:00Z",
  "restoredAt": "2026-12-20T04:25:00Z",
  "downtimeMinutes": 75,
  "locations": [ { "id": "…", "code": "POL", "name": "Polonnaruwa Rehabilitation Centre" } ],
  "asset": { "id": "…", "assetNumber": "AST-0042", "description": "Cisco Catalyst 2960 switch" },
  "assignedTo": { "membershipId": "…", "displayName": "Nimal Jayasuriya" },
  "recordedBy": { "membershipId": "…", "displayName": "Nimal Jayasuriya" },
  "resolution": null,
  "withdrawnReason": null,
  "caseCount": 4,
  "nextStatuses": [ "INVESTIGATING", "RESOLVED" ],
  "version": 3,
  "createdAt": "…",
  "updatedAt": "…"
}
```

**What an incident says**

- **Incident numbers** look like `INC-2026-0003`: per institution, in order, starting again
  each year, exactly like case numbers.
- **Categories:** `NETWORK`, `INTERNET`, `EMAIL`, `SERVER`, `SOFTWARE`, `SECURITY`, `POWER`,
  `OTHER`. **Severities:** `LOW`, `MEDIUM`, `HIGH`, `CRITICAL`.
- `major` marks a major incident. It is a flag of its own, not a severity: a disruption can be
  critical for one small office, or of medium severity for the whole institution. Left out
  when writing an incident down, it is `false`.
- `startedAt` is when the disruption began. Left out, it began now. It cannot be in the future
  (`400 incident.time-in-future`).
- `locationIds` are the locations affected (up to 50). An incident that is not tied to a place
  has none. A location of another institution, or one that does not exist, answers
  `404 location.not-found`; one that is no longer in use `409 location.inactive`.
- `assetId` names the asset at fault, if one is known. It follows the same rules as naming an
  asset on a case (`404 asset.not-found`, `409 asset.disposed`, `asset.withdrawn`). Unlike a
  case, the incident does not copy the asset: `asset` is shown as the register describes it
  now.
- Whoever writes an incident down is responsible for it (`assignedTo`) until it is given to
  someone else.

**Stages**

| Stage | Meaning | Can become |
|---|---|---|
| `OPEN` | Written down, nobody has started on it | `INVESTIGATING`, `MITIGATED`, `RESOLVED` |
| `INVESTIGATING` | Being looked into | `MITIGATED`, `RESOLVED` |
| `MITIGATED` | Things work again by a workaround; the cause is still there | `INVESTIGATING`, `RESOLVED` |
| `RESOLVED` | Put right | `INVESTIGATING` (it broke again), `CLOSED` |
| `CLOSED` | Finished. Final | - |
| `WITHDRAWN` | Entered by mistake. Final. Reached with `POST /{id}/withdraw`, not here | - |

- `nextStatuses` lists where the incident can go from where it is. Any other move answers
  `409 incident.invalid-status-transition`.
- **`MITIGATED` needs `note`**: the workaround, so that people know what to do meanwhile
  (`400 incident.note-required`).
- **`RESOLVED` needs `resolution`**: what put it right (`400 incident.resolution-required`).
- **Going back to `INVESTIGATING`** from `MITIGATED` or `RESOLVED` needs `note` saying why,
  and takes back `restoredAt` and `resolution`: things do not work after all.
- `restoredAt` is when things worked again. It is set on `MITIGATED` and `RESOLVED`: the
  moment sent, otherwise now. Resolving an incident that was mitigated keeps the moment of
  the workaround unless another is sent, because things did not start working again just
  now. It cannot be in the future (`400 incident.time-in-future`) or before `startedAt`
  (`409 incident.restored-before-started`). Sent with any other move, it is ignored.
- `downtimeMinutes` is the time from `startedAt` to `restoredAt`, in whole minutes; `null`
  while things do not work. It is worked out, not stored.
- Nothing more can be done to a closed or withdrawn incident: no correction, move, update,
  new person responsible or case (`409 incident.closed`, `incident.withdrawn`).

**Who is responsible**

- Somebody is always responsible for an incident; it cannot be given to nobody.
- Only an active member who may handle incidents can be made responsible
  (`409 incident.assignee-not-eligible`). An unknown member, or one of another institution,
  answers `404 membership.not-found`.
- Naming whoever already is responsible changes nothing and records nothing.

**Corrections and mistakes**

- `PUT /{id}` replaces what the incident says; `locationIds` and `assetId` that are left out
  are cleared. It adds a `DETAILS_CHANGED` entry whose `note` lists each change, for example
  `Severity: High → Critical; Affected locations: added Kandy District Office; removed Head Office`.
  Sending the same again changes nothing and records nothing.
- It needs the `version` last read (`409 incident.stale-version` otherwise). The affected
  locations are part of what an incident says, so changing only them moves `version` on too.
- Only a newly chosen location or asset is checked. One that has gone out of use since stays
  on the incidents that already name it.
- `PUT /{id}` does not change the stage, `restoredAt`, `resolution` or who is responsible.
  While things work again, `startedAt` cannot be corrected to after `restoredAt`
  (`409 incident.restored-before-started`).
- **`WITHDRAWN`**: an incident entered by mistake is withdrawn with a reason, not deleted. It
  stays on record with `withdrawnReason` and keeps its number. The cases that were part of it
  are let go, so they can be made part of the right one. A closed incident cannot be
  withdrawn.

**Progress updates and the timeline**

A timeline entry is
`{ "id", "type", "actor": { "membershipId", "displayName" }, "occurredAt", "fromStatus", "toStatus", "note" }`.

| `type` | What is filled in besides `actor` and `occurredAt` |
|---|---|
| `RECORDED` | `toStatus` (`OPEN`) |
| `DETAILS_CHANGED` | `note` lists what changed |
| `STATUS_CHANGED` | `fromStatus`, `toStatus`; `note` holds what was written about the move, or the resolution |
| `ASSIGNED` | `note` names who was responsible and who is now, for example `Nimal Jayasuriya → Kumari Perera` |
| `UPDATE` | `note` holds the progress update |
| `CASE_LINKED`, `CASE_UNLINKED` | `note` names the case, for example `IT-2026-0042: No internet` |
| `WITHDRAWN` | `note` holds the reason |

- A progress update says something about the incident; it does not change the incident, not
  even its `version`.
- Entries are only ever added. Nothing in a timeline can be edited or removed.

**The cases that are part of an incident**

- `PUT /{id}/cases/{caseId}` makes a case part of the incident; `DELETE` takes it off again.
  Both answer with the incident. `GET /{id}/cases` lists
  `{ "id", "caseNumber", "title", "status", "linkedAt" }`.
- **A case is part of one incident at a time.** Linking it to a second answers
  `409 incident.case-already-linked`; take it off the first one before. Linking it to the
  incident it already belongs to changes nothing.
- Taking off a case that is not part of the incident answers `404 incident.case-not-linked`;
  an unknown case, or one of another institution, `404 case.not-found`.
- **The case's timeline is told** (see Cases): `INCIDENT_LINKED` and `INCIDENT_UNLINKED`, and
  then `INCIDENT_MITIGATED`, `INCIDENT_RESOLVED`, `INCIDENT_REOPENED` and
  `INCIDENT_WITHDRAWN` as the incident moves. The workaround and the resolution are quoted,
  so whoever reported the case reads there what to do and what put it right.
- **An incident never moves its cases.** Resolving the incident does not close them: each case
  is finished in its own time, by whoever handles it.
- A closed incident keeps its cases. A withdrawn one lets them go.
- `GET /cases/{caseId}/incident` (see Cases) shows the incident a case is part of, in short,
  to anyone who can see the case.

**What is disrupted right now**

`GET /current` is for every member. It lists the incidents that are `OPEN`, `INVESTIGATING`
or `MITIGATED`: major ones first, then the most severe, then the most recent.

```json
[
  { "id": "…", "incidentNumber": "INC-2026-0003", "status": "MITIGATED", "category": "NETWORK",
    "severity": "CRITICAL", "major": true, "title": "Network down at Polonnaruwa",
    "startedAt": "2026-12-20T03:10:00Z", "restoredAt": "2026-12-20T04:25:00Z",
    "locations": [ { "id": "…", "code": "POL", "name": "Polonnaruwa Rehabilitation Centre" } ] }
]
```

- It is enough to know that something is down, where, and since when, before reporting a
  case about it. It says nothing of the description, the timeline, the cases or who is
  responsible; those stay with IT staff.
- It is not narrowed to the caller's own location: a disruption at Head Office can be why
  something does not work at a centre.

Error codes: `incident.not-found`, `incident.stale-version`, and those named above.

## Problems

Under `/api/v1/institutions/{institutionId}/problems`. A problem is the cause behind trouble
that keeps coming back: a switch that fails every few weeks, a printer that case after case is
reported about. An incident is over when things work again; a problem is over when the trouble
will not come back. A problem gathers the incidents and cases it is behind, says what to do
meanwhile, and carries the corrective actions: what is to be done, by whom and by when.

IT Officers and Institution Administrators see problems (`institution.problem.view`) and work
on them (`institution.problem.manage`). Every other member gets `403` on everything here.

| Method and path | Needs | Purpose |
|---|---|---|
| `POST /` | manage | Write down a problem. Body: `title`, `description`, `category`; optional `assetId`, `workaround`, `knownIssue`, `incidentIds`, `caseIds`. Answers `201`. |
| `GET /?status=&open=&category=&knownIssue=&assetId=&assignedTo=&incidentId=&caseId=&q=&page=&size=&sort=` | view | List problems, most recently written down first. `open=true` narrows to those still being worked on. `incidentId` and `caseId` find the problems behind an incident or a case. `q` matches text in the problem number or the title. Sortable by `createdAt`, `problemNumber`. |
| `GET /known-issues` | view | The known issues, each with what to do meanwhile. A plain list. |
| `GET /candidates` | view | Where trouble repeats. Worked out each time. |
| `GET /open-actions` | view | Every corrective action still to be done, across all problems. A plain list. |
| `GET /{id}` | view | Get one problem. |
| `PUT /{id}` | manage | Correct what the problem says. Body: `title`, `description`, `category`, `knownIssue`, `version`; optional `assetId`, `rootCause`, `workaround`. |
| `POST /{id}/status` | manage | Move it to another stage. Body: `status`; optional `note`, `rootCause`, `resolution`. |
| `PUT /{id}/assignee` | manage | Make someone responsible. Body: `{"membershipId"}`. |
| `POST /{id}/updates` | manage | Add a note on how the work is going. Body: `{"text"}` (up to 4000 characters). Answers `201` with the timeline entry. |
| `POST /{id}/withdraw` | manage | Mark the problem as entered by mistake. Body: `{"reason"}`. |
| `GET /{id}/timeline?page=&size=&sort=` | view | Everything that has happened to the problem, oldest first (`sort=occurredAt,desc` for newest first). Default `size` is 50. |
| `GET /{id}/incidents` | view | The incidents the problem is behind, in the order they were linked. A plain list. |
| `PUT /{id}/incidents/{incidentId}`, `DELETE /{id}/incidents/{incidentId}` | manage | Link an incident, or take it off again. No body. |
| `GET /{id}/cases` | view | The cases the problem is behind, in the order they were linked. A plain list. |
| `PUT /{id}/cases/{caseId}`, `DELETE /{id}/cases/{caseId}` | manage | Link a case, or take it off again. No body. |
| `GET /{id}/actions` | view | The corrective actions of the problem, open or not: those due soonest first. A plain list. |
| `POST /{id}/actions` | manage | Ask for something to be done. Body: `description`, `assignedTo`, `dueOn`. Answers `201`. |
| `PUT /{id}/actions/{actionId}` | manage | Change an open action. Body: `description`, `assignedTo`, `dueOn`, `version`. |
| `POST /{id}/actions/{actionId}/complete` | manage | Say the action was done. Body: optional `note` (send `{}` for none). |
| `POST /{id}/actions/{actionId}/drop` | manage | Give the action up. Body: `{"reason"}`. |

```json
{
  "id": "…",
  "problemNumber": "PRB-2026-0002",
  "status": "IDENTIFIED",
  "category": "HARDWARE",
  "title": "Core switch at Polonnaruwa keeps failing",
  "description": "The network at the centre has gone down three times since October.",
  "rootCause": "The power supply overheats: the rack has no ventilation.",
  "workaround": "Switch the rack off for ten minutes, then on again.",
  "knownIssue": true,
  "asset": { "id": "…", "assetNumber": "AST-0042", "description": "Cisco Catalyst 2960 switch" },
  "assignedTo": { "membershipId": "…", "displayName": "Nimal Jayasuriya" },
  "recordedBy": { "membershipId": "…", "displayName": "Nimal Jayasuriya" },
  "resolution": null,
  "withdrawnReason": null,
  "incidentCount": 3,
  "caseCount": 1,
  "openActionCount": 2,
  "nextStatuses": [ "INVESTIGATING", "RESOLVED" ],
  "version": 4,
  "createdAt": "…",
  "updatedAt": "…"
}
```

**What a problem says**

- **Problem numbers** look like `PRB-2026-0002`: per institution, in order, starting again each
  year.
- **Categories:** `HARDWARE`, `NETWORK`, `INTERNET`, `EMAIL`, `SERVER`, `SOFTWARE`, `SECURITY`,
  `POWER`, `OTHER`.
- `assetId` names the asset the trouble keeps happening to, if the problem is about one
  (`404 asset.not-found`, `409 asset.disposed`, `asset.withdrawn`). `asset` is shown as the
  register describes it now, and the problem appears in that asset's service history.
- `workaround` says what to do meanwhile, if anything is known to help.
- `incidentIds` and `caseIds` (up to 50 each) link what made someone notice the problem straight
  away, exactly as the link requests below would.
- Whoever writes a problem down is responsible for it (`assignedTo`) until it is given to
  someone else. Only an active member who may work on problems can be made responsible
  (`409 problem.assignee-not-eligible`; an unknown member is `404 membership.not-found`).

**Stages**

| Stage | Meaning | Can become |
|---|---|---|
| `OPEN` | Written down, nobody has started on it | `INVESTIGATING`, `IDENTIFIED` |
| `INVESTIGATING` | The cause is being looked for | `IDENTIFIED` |
| `IDENTIFIED` | The root cause is known; something is being done about it | `INVESTIGATING` (it was not the cause), `RESOLVED` |
| `RESOLVED` | Something was done about the cause | `IDENTIFIED` (the trouble came back), `CLOSED` |
| `CLOSED` | Finished. Final | - |
| `WITHDRAWN` | Entered by mistake. Final. Reached with `POST /{id}/withdraw`, not here | - |

- `nextStatuses` lists where the problem can go from where it is. Any other move answers
  `409 problem.invalid-status-transition`.
- **`IDENTIFIED` needs `rootCause`** (`400 problem.root-cause-required`).
- **`RESOLVED` needs `resolution`**: what was done so that it will not happen again
  (`400 problem.resolution-required`). **It also needs every action to have ended**
  (`409 problem.actions-open`): a problem is not over while something is still to be done.
- **Going back needs `note`** saying why (`400 problem.note-required`). Back to
  `INVESTIGATING` takes the root cause back: the problem stops claiming to know it. Back to
  `IDENTIFIED` takes the resolution back and keeps the root cause, unless a new `rootCause` is
  sent with the move.
- **A problem does not claim to know its cause before it is identified, and always says it
  afterwards.** `rootCause` is `null` while the problem is `OPEN` or `INVESTIGATING`, and
  sending one with `PUT /{id}` then answers `409 problem.root-cause-too-early`. From
  `IDENTIFIED` on, `PUT /{id}` can reword it but not leave it out
  (`409 problem.root-cause-required`).
- Nothing more can be done to a closed or withdrawn problem (`409 problem.closed`,
  `problem.withdrawn`).

**Known issues**

- `knownIssue` marks a problem that IT staff should recognise when a new case or incident
  comes in. **A known issue tells people what to do meanwhile**: marking one without a
  `workaround`, or taking the workaround off one, answers `400 problem.workaround-required`.
- `GET /known-issues` lists the marked problems that are still being worked on (`OPEN`,
  `INVESTIGATING`, `IDENTIFIED`), in the order they were written down:
  `{ "id", "problemNumber", "status", "category", "title", "workaround", "rootCause", "asset" }`.
  Once a problem is resolved the cause is gone and there is nothing left to recognise, so it
  drops off the list without anyone taking the mark off.
- A withdrawn problem loses its mark.

**The incidents and cases a problem is behind**

- `PUT /{id}/incidents/{incidentId}` and `PUT /{id}/cases/{caseId}` link them; `DELETE` takes
  them off. All answer with the problem. Linking what is already linked changes nothing.
  Linking and taking off do not change the problem's `version`.
- **An incident or a case may have several problems behind it.** This is unlike a case in an
  incident: one outage can have more than one cause.
- `GET /{id}/incidents` lists `{ "id", "incidentNumber", "title", "status", "startedAt", "linkedAt" }`;
  `GET /{id}/cases` lists `{ "id", "caseNumber", "title", "status", "linkedAt" }`.
- An unknown incident or case, or one of another institution, answers `404 incident.not-found`
  or `404 case.not-found`. A withdrawn incident cannot be linked (`409 incident.withdrawn`).
  Taking off what is not linked answers `404 problem.incident-not-linked` or
  `problem.case-not-linked`.
- **Incidents and cases are not told.** Nothing is written to their timelines, and they are
  never moved. To see the problems behind an incident or a case, ask
  `GET /?incidentId=` or `GET /?caseId=`.

**Corrective actions**

```json
{
  "id": "…",
  "description": "Fit a fan in the rack.",
  "assignedTo": { "membershipId": "…", "displayName": "Sunil Fernando" },
  "dueOn": "2027-01-15",
  "status": "OPEN",
  "overdue": false,
  "addedBy": { "membershipId": "…", "displayName": "Nimal Jayasuriya" },
  "closedAt": null,
  "closedBy": null,
  "closedNote": null,
  "version": 0,
  "createdAt": "…"
}
```

- An action says **what** (`description`, up to 1000 characters), **who** (`assignedTo`, a
  membership id) and **by when** (`dueOn`).
- **Whoever is to do it can be any active member**, not only IT staff: buying a part or
  approving a change is often for someone else (`409 problem.action-assignee-not-active`,
  `404 membership.not-found`). Only those who work on problems see actions and say what came
  of them.
- `dueOn` cannot be a day that has already passed (`400 problem.action-due-in-past`). When an
  action is changed, a day that stays as it was is not checked again, so a late action can
  still be reworded or given to someone else.
- `overdue` is `true` for an open action whose `dueOn` has passed. It is worked out, not
  stored.
- An action ends in one of two ways: **done** (`POST …/complete`, with a `note` on what came
  of it if there is anything to say) or **dropped** (`POST …/drop`, with the `reason`). After
  that it is a record and cannot be changed (`409 problem.action-closed`). There is no
  reopening; ask for a new one.
- `PUT …/actions/{actionId}` needs the action's `version` (`409 problem.action-stale-version`).
  Sending the same again changes nothing.
- An action asked for under another problem answers `404 problem.action-not-found`.
- **Actions are asked for while the problem is being worked on.** A resolved problem has
  nothing left to do (`409 problem.resolved`); move it back to `IDENTIFIED` first.
- Asking for an action, or ending one, does not change the problem's `version`.
- `GET /open-actions` lists every open action across problems, those due soonest first, so the
  late ones lead: `{ "problem": { "id", "problemNumber", "title", "status" }, "action": { … } }`.

**Where trouble repeats**

`GET /candidates` points out what might deserve a problem:

```json
{
  "since": "2026-06-21",
  "threshold": 3,
  "assets": [
    { "asset": { "id": "…", "assetNumber": "AST-0017", "description": "HP LaserJet Pro M404dn" },
      "caseCount": 3,
      "cases": [ { "id": "…", "caseNumber": "IT-2026-0031", "title": "Paper jam", "status": "CLOSED" } ],
      "problems": [] }
  ],
  "incidents": [
    { "category": "NETWORK",
      "location": { "id": "…", "code": "POL", "name": "Polonnaruwa Rehabilitation Centre" },
      "incidentCount": 3,
      "incidents": [ { "id": "…", "incidentNumber": "INC-2026-0003", "title": "Network down", "status": "CLOSED", "startedAt": "…" } ],
      "problems": [ { "id": "…", "problemNumber": "PRB-2026-0002", "title": "Core switch keeps failing", "status": "IDENTIFIED" } ] }
  ]
}
```

- `assets`: assets named by at least `threshold` cases reported since `since`. Cancelled
  cases do not count.
- `incidents`: a kind of incident (its `category`) that began at one location at least
  `threshold` times since `since`. Withdrawn incidents do not count, and neither do incidents
  tied to no location. An incident that affects several locations counts at each.
- `problems` names the problems that already look at it: those linked to one of the listed
  cases or incidents and, for an asset, those about the asset. Withdrawn problems are left
  out. An empty list means nobody has asked why yet.
- The busiest lead. **Nothing is stored**: the list is worked out from the cases and incidents
  each time, and nothing is created from it by itself. To act on a line, write a problem down
  with its `assetId`, `incidentIds` or `caseIds`.
- By default trouble repeats at 3 times within 6 months
  (`civicdesk.problem.repeat-threshold`, `civicdesk.problem.repeat-months`).

**Corrections, mistakes and the timeline**

- `PUT /{id}` replaces what the problem says; an `assetId` or `workaround` that is left out is
  taken off. It adds a `DETAILS_CHANGED` entry whose `note` lists what changed, for example
  `Category: Network → Hardware; Workaround added; Known issue: no → yes`. Long texts are not
  quoted: the entry says `Description changed` or `Root cause reworded`. Sending the same again
  changes nothing. It needs the `version` last read (`409 problem.stale-version`).
- **`WITHDRAWN`**: a problem entered by mistake is withdrawn with a reason, not deleted. It
  stays on record with `withdrawnReason` and keeps its number and its links. Actions that
  were still open are dropped, with the note `The problem was withdrawn.` A closed problem
  cannot be withdrawn.

A timeline entry is
`{ "id", "type", "actor": { "membershipId", "displayName" }, "occurredAt", "fromStatus", "toStatus", "note" }`.

| `type` | What is filled in besides `actor` and `occurredAt` |
|---|---|
| `RECORDED` | `toStatus` (`OPEN`) |
| `DETAILS_CHANGED` | `note` lists what changed |
| `STATUS_CHANGED` | `fromStatus`, `toStatus`; `note` holds the root cause when it was identified, the resolution when it was resolved, and otherwise what was written about the move |
| `ASSIGNED` | `note` names who was responsible and who is now |
| `UPDATE` | `note` holds the update |
| `INCIDENT_LINKED`, `INCIDENT_UNLINKED`, `CASE_LINKED`, `CASE_UNLINKED` | `note` names the incident or case, for example `INC-2026-0003: Network down at Polonnaruwa` |
| `ACTION_ADDED` | `note` says what, who and by when, for example `Fit a fan in the rack (Sunil Fernando, by 2027-01-15)` |
| `ACTION_CHANGED` | `note` names the action and what changed |
| `ACTION_DONE`, `ACTION_DROPPED` | `note` names the action and what came of it or why it was dropped |
| `WITHDRAWN` | `note` holds the reason |

Entries are only ever added. An update does not change the problem, not even its `version`.

Error codes: `problem.not-found`, `problem.stale-version`, and those named above.

## Procurement requests

Under `/api/v1/institutions/{institutionId}/procurement-requests`. A procurement request asks
for something to be bought: equipment, software or a licence, a repair by someone outside. It
says what is wanted, item by item, why, and for which department, and it gathers the
quotations suppliers gave. Once handed in it is approved in two steps, ordered, received and
closed, and what arrived is entered in the asset register. **CivicDesk follows the request; it
does not replace procurement regulations or the accounts.**

**Who has to do with requests**

| Permission | Held by | Lets them |
|---|---|---|
| `institution.procurement.request` | Institution Administrator, IT Officer, Asset Manager, Department Manager | Write requests, and see and work on their own |
| `institution.procurement.view-department` | Department Manager | See the requests made for the department they are placed in |
| `institution.procurement.manage` | Institution Administrator, IT Officer, Asset Manager | See every request and work on any of them; order, receive and close |
| `institution.procurement.approve-department` | Department Manager | Approve or reject the requests made for the department they are placed in: the first step |
| `institution.procurement.approve` | Institution Administrator | Give the final approval, or reject; stand in for the first step where the department has nobody else |

- Ordinary staff get `403 auth.forbidden` on everything here. They report a case, and IT staff
  write the request when something has to be bought.
- **A request the member may not see answers `404 procurement.not-found`**, exactly like one
  that does not exist. This holds for everything under it: its timeline, quotations and files.
- **Seeing is not changing.** A Department Manager reads the requests of their department, but
  changes only those they wrote: anything else answers `403 procurement.change-not-allowed`.
  "Working on" a request below means: whoever wrote it, and those who look after procurement.
- **Looking after procurement is not deciding it.** IT Officers and Asset Managers work on
  every request and neither approve nor reject any.
- Drafts are seen by the same people as any other request.

| Method and path | Purpose |
|---|---|
| `POST /` | Start a request, as a draft. Body: `kind`, `title`, `justification`; optional `departmentId`, `neededBy`, `caseId`, `assetId`, `items`. Answers `201`. |
| `GET /?status=&open=&awaitingDecision=&kind=&departmentId=&requestedBy=&mine=&caseId=&assetId=&q=&page=&size=&sort=` | List the requests the member may see, most recently written first. `open=true` narrows to those there is still something to do about (`false`: closed, rejected or cancelled). `awaitingDecision=true` narrows to those waiting to be approved or rejected, by whomever (`SUBMITTED` or `DEPARTMENT_APPROVED`): exactly what the overview counts as waiting for a decision. `mine=true` narrows to their own. `q` matches text in the request number or the title. Sortable by `createdAt`, `requestNumber`, `neededBy`. |
| `GET /{id}` | Get one request, with its items. |
| `PUT /{id}` | Change a draft. Body as for `POST`, plus `version`. |
| `POST /{id}/status` | Hand it in, send it back, cancel it or close it. Body: `status` (`SUBMITTED`, `DRAFT`, `CANCELLED` or `CLOSED`); optional `note`. |
| `POST /{id}/approve` | Approve it at the step it is waiting for. Body: optional `note` (send `{}` for none). |
| `POST /{id}/reject` | Reject it at the step it is waiting for. Body: `{"reason"}`. |
| `POST /{id}/order` | Note that it was ordered. Body: `orderReference`, `orderedOn`; optional `expectedOn`. |
| `POST /{id}/receipt` | Note that what was ordered arrived. Body: `receivedOn`; optional `reference`, `note`. |
| `POST /{id}/assets` | Enter one piece of what arrived in the asset register. Body: `lineNumber`, `category`, `locationId`; optional `description`, `serialNumber`, `inventoryNumber`, `warrantyUntil`, `unitCost`, `notes`. Answers `201`. |
| `GET /{id}/timeline?page=&size=&sort=` | Everything that has happened to the request, oldest first (`sort=occurredAt,desc` for newest first). Default `size` is 50. |
| `GET /{id}/quotations` | The quotations of the request, in the order they were added, withdrawn ones included. A plain list. |
| `POST /{id}/quotations` | Add what a supplier offered. Body: `supplier`, `quotedOn`, `amount`; optional `supplierReference`, `validUntil`, `note`. Answers `201`. |
| `PUT /{id}/quotations/{quotationId}` | Correct a quotation. Body as for `POST`, plus `version`. |
| `POST /{id}/quotations/{quotationId}/withdraw` | Mark a quotation as added by mistake. Body: `{"reason"}`. |
| `PUT /{id}/quotations/{quotationId}/recommendation` | Mark it as the one to go with. Body: optional `reason` (send `{}` for none). |
| `DELETE /{id}/quotations/{quotationId}/recommendation` | Take the mark back. |
| `POST /{id}/quotations/{quotationId}/files` | Attach a scanned copy, as the form part `file`. Answers `201`. |
| `GET /{id}/quotations/{quotationId}/files` | The files of a quotation, withdrawn ones included. A plain list. |
| `GET /{id}/quotations/{quotationId}/files/{fileId}/content` | Download a file. |
| `POST /{id}/quotations/{quotationId}/files/{fileId}/withdraw` | Mark a file as attached by mistake. Body: `{"reason"}`. |

Reading needs `request`, `view-department` or `manage`; writing needs `request` or `manage`.
Approving and rejecting need one of the two `approve` permissions; ordering, receiving and
entering assets need `manage`.

```json
{
  "id": "…",
  "requestNumber": "PR-2026-0003",
  "status": "RECEIVED",
  "kind": "EQUIPMENT",
  "title": "Replacement power supply",
  "justification": "The power supply of the core switch failed and cannot be repaired.",
  "department": { "id": "…", "code": "IT", "name": "IT Division" },
  "neededBy": "2027-01-23",
  "linkedCase": { "id": "…", "caseNumber": "IT-2026-0042", "title": "Core switch is dead", "status": "IN_PROGRESS" },
  "asset": { "id": "…", "assetNumber": "AST-0042", "description": "Cisco Catalyst 2960 switch" },
  "requestedBy": { "membershipId": "…", "displayName": "Nimal Silva" },
  "items": [
    { "lineNumber": 1, "description": "Power supply PWR-C2-640WAC", "quantity": 2, "estimatedUnitPrice": 6250.50, "estimatedTotal": 12501.00, "registeredCount": 1 },
    { "lineNumber": 2, "description": "Rack fan", "quantity": 3, "estimatedUnitPrice": 1500.00, "estimatedTotal": 4500.00, "registeredCount": 0 }
  ],
  "estimatedTotal": 17001.00,
  "quotationCount": 2,
  "recommendation": { "quotationId": "…", "supplier": "Lanka Computers", "amount": 12500.00, "reason": "They hold the part in stock.", "cheapest": false },
  "submittedAt": "…",
  "departmentApproval": { "by": { "membershipId": "…", "displayName": "Chandra Bandara" }, "at": "…", "note": "The switch serves the whole floor." },
  "approval": { "by": { "membershipId": "…", "displayName": "Kamala Perera" }, "at": "…", "note": null, "quotationId": "…", "supplier": "Lanka Computers", "amount": 12500.00 },
  "rejection": null,
  "order": { "reference": "PO/2026/118", "orderedOn": "2026-12-28", "expectedOn": "2027-01-11" },
  "receipt": { "receivedOn": "2027-01-08", "reference": "GRN-0457" },
  "registeredAssets": [
    { "lineNumber": 1, "id": "…", "assetNumber": "AST-0107", "description": "Power supply PWR-C2-640WAC", "registeredBy": { "membershipId": "…", "displayName": "Padma Wijesinghe" }, "registeredAt": "…" }
  ],
  "cancelledReason": null,
  "closingNote": null,
  "nextStatuses": [ "CLOSED" ],
  "canDecide": false,
  "version": 7,
  "createdAt": "…",
  "updatedAt": "…"
}
```

**What a request says**

- **Request numbers** look like `PR-2026-0003`: per institution, in order, starting again each
  year. A draft has its number from the start.
- **Kinds:** `EQUIPMENT`, `SOFTWARE` (software, or a licence or subscription), `REPAIR_SERVICE`
  (paying someone outside to repair or service something), `OTHER`.
- `justification` says why it is needed, and is required.
- `departmentId` is the department it is for. Left out, it is the one the writer is placed in;
  a writer placed in none must say (`400 procurement.department-required`). **Only those who
  look after procurement may ask for a department other than their own**
  (`403 procurement.department-not-allowed`). An unknown one is `404 department.not-found`,
  one no longer in use `409 department.inactive`.
- `neededBy` cannot be a day that has already passed (`400 procurement.needed-by-in-past`).
  A day that stays as it was is not checked again when a draft is changed.
- `caseId` names the case the request came from, such as a repair that needs a part. It must
  be a case the writer may see (`404 case.not-found`). `assetId` names the asset being repaired
  or replaced (`404 asset.not-found`, `409 asset.disposed`, `asset.withdrawn`). Both are shown
  as they are now, also to a reader of the request who could not open the case itself.
- `items` say what is asked for, line by line: `description` (up to 500 characters),
  `quantity` (at least 1) and `estimatedUnitPrice` (0 or more, at most two decimals). Up to 50.
  `estimatedTotal` is worked out, per line and for the whole request; it is never sent.
- **All amounts are in rupees.**

**Stages**

| Stage | Meaning | Can become |
|---|---|---|
| `DRAFT` | Being written. Nobody has been asked for anything yet | `SUBMITTED`, `CANCELLED` |
| `SUBMITTED` | Handed in. What it asks for is fixed. Waiting for the department | `DEPARTMENT_APPROVED`, `DRAFT` (sent back to be changed), `REJECTED`, `CANCELLED` |
| `DEPARTMENT_APPROVED` | The department agrees. Waiting for the institution's final approval | `APPROVED`, `DRAFT`, `REJECTED`, `CANCELLED` |
| `APPROVED` | Approved, on one quotation. To be ordered | `ORDERED`, `CANCELLED` |
| `ORDERED` | Ordered from the supplier | `RECEIVED`, `CANCELLED` |
| `RECEIVED` | What was ordered has arrived | `CLOSED` |
| `CLOSED` | Finished. Final | - |
| `REJECTED` | Refused by an approver. Final | - |
| `CANCELLED` | Given up. Final | - |

- `nextStatuses` lists where the request can go from where it is, whoever is reading. Any
  other move answers `409 procurement.invalid-status-transition`.
- **`POST /{id}/status` hands in, sends back, cancels and closes.** The other stages are
  reached through their own requests, because each says more than a note; asking for them
  here answers `400 procurement.status-has-own-request`.
- **Handing in needs at least one item** (`409 procurement.items-required`).
- **Sending back, cancelling and closing need `note`** (`400 procurement.note-required`).
  The note of a cancellation becomes `cancelledReason`, that of closing `closingNote`.
- **A submitted request is fixed**: `PUT /{id}` answers `409 procurement.not-draft`. To change
  it, send it back to `DRAFT`. Quotations are another matter: they can be added, corrected,
  withdrawn and recommended until the request has its final approval.
- `submittedAt` says when it was handed in. Sending it back clears it. A cancelled request
  keeps it, so it shows whether it was ever handed in.
- **Whoever works on a request may send it back, and so may whoever is to decide it.** A
  request sent back loses the department's approval: handed in again, it is decided afresh.
- **Cancelling** is for whoever works on the request until it has its final approval. From
  then on only those who look after procurement cancel it, as an order may have to be called
  off (`403 procurement.change-not-allowed`). Once it has arrived there is nothing to cancel.
- **Closing** is for those who look after procurement, once the request is `RECEIVED`.
- Nothing more can be done to a request that is cancelled, rejected or closed
  (`409 procurement.cancelled`, `procurement.rejected`, `procurement.closed`). It can still be
  read, files and all. A request entered by mistake is cancelled with that reason; nothing is
  deleted.
- **There is no fixed number of quotations.** How many are needed depends on the value and on
  the regulations. The request shows how many it has (`quotationCount`).

**Approving and rejecting**

A request is approved in two steps: first by its department, then finally by the institution.

| Step | The request is | Who decides |
|---|---|---|
| 1 | `SUBMITTED` | A Department Manager placed in the department the request is for |
| 2 | `DEPARTMENT_APPROVED` | An Institution Administrator |

- `POST /{id}/approve` approves at the step the request is waiting for, and
  `POST /{id}/reject` rejects at either. **A rejection needs `reason` and is final**: what is
  still wanted is asked for again in a new request. To have something changed instead, send
  the request back to `DRAFT` with a note.
- **Nobody decides a request they wrote themselves** (`403 procurement.own-request`), at
  either step, whatever roles they hold. The database holds this rule as well.
- **An Institution Administrator stands in for the department** when nobody there can decide:
  the department has no manager, or its only manager wrote the request. While another
  manager of the department can decide, the Administrator waits
  (`403 procurement.department-decides-first`).
- **A request an Institution Administrator wrote needs another Administrator** for the final
  approval. An institution whose only Administrator writes requests cannot have them approved
  until it has a second one.
- One person may take both steps, one after the other, if the request is not theirs and they
  may decide each.
- Anyone else who holds an approve permission and may see the request gets
  `403 procurement.decision-not-allowed`: a manager of another department, a manager at the
  final step, or anyone when the request is not waiting for a decision.
- **`canDecide`** on a request says whether whoever is reading may approve or reject it now.
  It is worked out for each reader, in lists as well.
- **The department's approval asks only whether the department wants it.** It needs no
  quotation.
- **The final approval is given on one quotation: the recommended one.** It needs a
  recommended quotation (`409 procurement.recommendation-required`) that is still valid
  (`409 procurement.quotation-expired`) and is the cheapest or says why not
  (`409 procurement.recommendation-unexplained`).
- The request keeps both decisions: `departmentApproval` and `approval` say who, when and
  what was said. `approval` also names the quotation and holds its amount as it was approved.
  `rejection` says who rejected it, when and, as its `note`, why.
- **Once finally approved, the quotations are fixed**: adding, correcting, withdrawing and
  recommending one, and attaching or withdrawing its files, answer
  `409 procurement.quotations-fixed`.

**Ordering and receiving**

For those who look after procurement (`institution.procurement.manage`).

- `POST /{id}/order` notes that an `APPROVED` request was ordered: `orderReference` (the
  number of the purchase order, required, up to 100 characters), `orderedOn` (not in the
  future: `400 procurement.order-date-in-future`) and, if known, `expectedOn`, the day the
  delivery is expected (not before `orderedOn`: `400 procurement.expected-before-order`).
  The supplier is that of the approved quotation.
- `POST /{id}/receipt` notes that what was ordered arrived: `receivedOn` (not in the future
  and not before `orderedOn`: `400 procurement.receipt-date-in-future`,
  `procurement.receipt-before-order`), optionally `reference` (the number of the delivery
  note or invoice) and a `note`.
- **Everything is received in one go.** Part deliveries are not followed.
- An order or a receipt that was noted wrongly cannot be corrected afterwards. Before it has
  arrived the request can be cancelled, with the reason, and asked for again.
- The request shows them as `order` and `receipt`.

**Entering what arrived in the asset register**

- `POST /{id}/assets` enters **one piece** of an item line as an asset, once the request is
  `RECEIVED` (`409 procurement.not-received` before, `409 procurement.closed` after). It is
  for those who look after procurement, and the register is asked too: without
  `institution.asset.manage` it answers `403 asset.register-not-allowed`.
- The body names the line (`lineNumber`; `404 procurement.item-not-found`) and says what the
  register cannot know: `category` and `locationId` (the store or place it was put), and where
  there is one, `serialNumber`, `inventoryNumber`, `warrantyUntil` and `notes`. `description`
  defaults to that of the line.
- **The rest is taken from the request**: the supplier is that of the approved quotation, the
  purchase date is the day it arrived, the purchase reference is the order reference. The
  purchase cost is `unitCost` if sent, otherwise the line's estimated unit price.
- The asset is registered like any other (see Assets): `IN_STORE`, in `GOOD` condition, with
  the next asset number, and its history says which request it was bought under. From there
  it is assigned and moved as usual. The rules of the register apply
  (`409 asset.inventory-number-taken`, `404 location.not-found`, `409 location.inactive`).
- **A line cannot give more assets than its quantity**
  (`409 procurement.line-fully-registered`). An asset counts against its line even if its
  register entry is withdrawn afterwards.
- **Nothing is entered by itself.** Software, licences, repairs and consumables are bought
  without becoming assets, so a request can be closed with nothing entered.
- It answers `201` with
  `{ "lineNumber", "id", "assetNumber", "description", "registeredBy", "registeredAt" }` and a
  `Location` header pointing at the new asset. The request lists what was entered as
  `registeredAssets`, and each item shows how many pieces of it were entered as
  `registeredCount`. Entering an asset moves the request's `version`.

**Changing a draft**

- `PUT /{id}` replaces what the draft says: a `neededBy`, `caseId` or `assetId` that is left
  out is taken off, and the items become exactly those sent, in that order. Only
  `departmentId` stays when left out.
- It needs the `version` last read (`409 procurement.stale-version`). The version also moves
  on when only the items changed.
- It adds a `DETAILS_CHANGED` entry whose `note` lists what changed, for example
  `Kind: Equipment → Repair service; Needed by: (none) → 2027-01-23; Items changed: estimated total Rs 12,500.00 → Rs 26,500.00`.
  Sending the same again changes nothing.
- A department, case or asset the draft already points at may stay even if it could not be
  chosen now; only a newly chosen one is checked.

**Quotations**

```json
{
  "id": "…",
  "supplier": "Lanka Computers",
  "supplierReference": "Q-118",
  "quotedOn": "2026-12-22",
  "amount": 12500.00,
  "validUntil": "2027-01-21",
  "expired": false,
  "note": "Includes delivery.",
  "cheapest": false,
  "recommended": true,
  "recommendationReason": "They hold the part in stock.",
  "fileCount": 1,
  "addedBy": { "membershipId": "…", "displayName": "Nimal Silva" },
  "withdrawn": false,
  "withdrawnReason": null,
  "withdrawnBy": null,
  "withdrawnAt": null,
  "version": 1,
  "createdAt": "…"
}
```

- `supplier` is free text, as on an asset; there is no register of suppliers.
  `supplierReference` is the number the supplier put on the quotation.
- `amount` is the whole offer and must be more than 0. `quotedOn` cannot be in the future
  (`400 procurement.quotation-date-in-future`), and `validUntil` cannot be before `quotedOn`
  (`400 procurement.quotation-validity-before-date`).
- `expired` is `true` once `validUntil` has passed. An expired quotation still counts; the
  flag is there for whoever decides. It is worked out, not stored.
- **`cheapest`** is `true` for every quotation that no other quotation of the request
  undercuts, so equal offers are all the cheapest. Withdrawn quotations are not compared.
- `PUT …/{quotationId}` needs the quotation's `version`
  (`409 procurement.quotation-stale-version`) and adds a `QUOTATION_CHANGED` entry listing
  what changed. Sending the same again changes nothing.
- **A quotation added by mistake is withdrawn with a reason, not deleted.** It stays listed,
  no longer counts, and cannot be touched again (`409 procurement.quotation-withdrawn`).
- A request can have 20 quotations at a time (`409 procurement.too-many-quotations`).
- A quotation is reached through its own request only (`404 procurement.quotation-not-found`).
- **Quotations do not change the request's `version`.**

**The recommended quotation**

- `PUT …/{quotationId}/recommendation` marks a quotation as the one to go with, in place of
  whichever was: a request recommends one at a time.
- **One that is not the cheapest needs `reason`**
  (`400 procurement.recommendation-reason-required`). The cheapest may give one too.
- `DELETE …/recommendation` takes the mark back
  (`404 procurement.quotation-not-recommended` if it was not the recommended one).
  Withdrawing the recommended quotation leaves the request recommending none.
- The request shows it as `recommendation`, with `cheapest` saying whether it is the cheapest
  **now**. A cheaper quotation may arrive after the recommendation was made: then `cheapest`
  turns `false`, and if no reason was given the request cannot be handed in until someone
  recommends again with a reason or recommends another
  (`409 procurement.recommendation-unexplained`).
- A request need not recommend anything to be handed in.

**Scanned copies of quotations**

They follow the rules of the scans of letters (see Scanned copies under Letters):

- One PDF, JPEG or PNG of up to 10 MB at a time, sent as the form part `file`. What the
  file is, is decided from its content (`400 file.type-not-allowed`, `file.empty`,
  `413 file.too-large`).
- A quotation holds up to 5 files at a time (`409 procurement.too-many-files`), and the same
  scan once at a time (`409 procurement.file-already-attached`).
- Whoever may see the request may download; whoever may work on it may attach and withdraw.
  Files are always sent as a download.
- A file attached by mistake is withdrawn with a reason. It stays listed and can no longer be
  downloaded (`409 procurement.file-withdrawn`); the same scan can then be attached again.
- Nothing can be attached to a withdrawn quotation, and nothing attached or withdrawn once
  the request has its final approval or is cancelled or rejected. The files can still be
  downloaded at every stage.
- An unknown file answers `404 procurement.file-not-found`.

A file is
`{ "id", "fileName", "contentType", "sizeBytes", "sha256", "uploadedBy", "uploadedAt", "withdrawn", "withdrawnReason", "withdrawnBy", "withdrawnAt" }`.

**What the case and the asset are told**

- **The case a request came from is told from the moment the request is handed in** (see
  Cases): `PROCUREMENT_SUBMITTED`, `PROCUREMENT_RETURNED`, `PROCUREMENT_APPROVED` (the final
  approval, with the supplier and the amount), `PROCUREMENT_REJECTED`, `PROCUREMENT_ORDERED`,
  `PROCUREMENT_RECEIVED` and `PROCUREMENT_CANCELLED`, with the request number, its title and
  what was said. Whoever follows the case reads there how far the purchase is, without being
  let into the request. A draft tells the case nothing, and neither does cancelling a draft.
  The department's approval and closing are not told. The case is never moved.
- `GET /?caseId=` lists the requests that came from a case, for those who may see them.
- **A request that names an asset appears in that asset's service history** (kind
  `PROCUREMENT`) once it is handed in, and stays there if it is cancelled or rejected
  afterwards. A draft does not appear.
- **An asset entered from a request shows that request in its service history** too, as
  `Bought under this request: …`, on the day the request was handed in.

**The timeline**

A timeline entry is
`{ "id", "type", "actor": { "membershipId", "displayName" }, "occurredAt", "fromStatus", "toStatus", "note" }`.

| `type` | What is filled in besides `actor` and `occurredAt` |
|---|---|
| `RECORDED` | `toStatus` (`DRAFT`) |
| `DETAILS_CHANGED` | `note` lists what changed |
| `STATUS_CHANGED` | `fromStatus`, `toStatus`; `note` holds what was said about the move. A final approval names the quotation it was given on, an order the reference, the supplier and the days, a receipt the day and the delivery note |
| `QUOTATION_ADDED` | `note` describes the quotation, for example `Lanka Computers, Rs 12,500.00 (ref Q-118)` |
| `QUOTATION_CHANGED` | `note` names the supplier and what changed |
| `QUOTATION_WITHDRAWN` | `note` describes the quotation and gives the reason |
| `QUOTATION_RECOMMENDED` | `note` describes the quotation, says if it is the cheapest, and gives the reason if there is one |
| `RECOMMENDATION_REMOVED` | `note` describes the quotation that is no longer recommended |
| `FILE_ADDED`, `FILE_WITHDRAWN` | `note` names the supplier and the file, and the reason for a withdrawal |
| `ASSET_REGISTERED` | `note` names the asset and the line, for example `AST-0107: Power supply PWR-C2-640WAC (line 1)` |

Entries are only ever added.

Error codes: `procurement.not-found`, `procurement.change-not-allowed`, and those named above.

## Notifications

Under `/api/v1/institutions/{institutionId}/notifications`. Every working member of an
institution has an inbox there. It holds two kinds of thing: **notifications**, which say that
something happened to a record the member has to do with, and **reminders**, which say that
something has been waiting too long. Nothing is sent by email; the inbox is inside CivicDesk.

- **No permission is needed.** Ordinary staff have an inbox like everyone else.
- **Everything here is the signed-in member's own.** There is no way to read, count or mark
  anybody else's notifications, for an Institution Administrator either. A notification that
  is somebody else's answers `404 notification.not-found`, exactly like one that does not
  exist.
- **A member is only told of records they may open.** The one exception is something they are
  asked to do about a problem (see below).
- **Nobody is told of what they did themselves**, and only working members are told: somebody
  suspended or removed gets nothing while they are away.

| Method and path | Purpose |
|---|---|
| `GET /?read=&page=&size=&sort=` | The member's notifications, newest first. `read=false` narrows to those not yet read, `read=true` to those read. Default `size` is 20. Sortable by `occurredAt` only (`sort=occurredAt,asc` for oldest first). |
| `GET /unread-count` | `{ "unread": 3 }`. Cheap enough for a screen to ask often. |
| `POST /{id}/read` | Mark one as read. Answers the notification. Doing it again changes nothing: `readAt` keeps the moment it was first read. |
| `POST /read-all` | Mark all as read. Answers `{ "marked": 2 }`, how many were unread until now. |

```json
{
  "id": "…",
  "kind": "PROCUREMENT_SUBMITTED",
  "reminder": false,
  "subject": { "type": "PROCUREMENT_REQUEST", "id": "…", "reference": "PR-2026-0003", "partId": null },
  "message": "\"Replacement power supply\" was handed in and waits for your decision.",
  "actor": { "membershipId": "…", "displayName": "Nimal Silva" },
  "occurredAt": "…",
  "read": false,
  "readAt": null
}
```

- `subject` is the record it is about, so a screen can take the reader there. `type` is one of
  `CASE`, `TRANSFER`, `INCIDENT`, `PROBLEM`, `PROCUREMENT_REQUEST`, `ASSET`; `reference` is the
  record as people quote it. `partId` is filled in only where a record holds several things
  that can each wait: for a problem, it is the corrective action.
- `message` is one or two plain sentences, at most 500 characters. It may quote the record.
- `actor` is whoever did what the notification tells of. A reminder has none.
- **Nothing is ever taken out of an inbox.** Reading a notification only marks it.

**What happens, and who is told**

| `kind` | When | Who is told |
|---|---|---|
| `CASE_REPORTED` | A new case is reported | The IT Officers |
| `CASE_ASSIGNED` | A case is given to somebody | That person. Taking a case oneself tells nobody |
| `CASE_STATUS_CHANGED` | A case moves to another stage | Whoever reported it and whoever works on it |
| `CASE_COMMENTED` | Somebody comments on a case | Whoever reported it and whoever works on it |
| `CASE_APPROVAL_NEEDED` | A case moves to `AWAITING_APPROVAL` | Those who can decide it: the Institution Administrators, and the Department Managers of the case's department |
| `TRANSFER_DISPATCHED`, `TRANSFER_RECEIVED` | The item of a transfer leaves or arrives, on its way out or back | Whoever asked for the transfer, and whoever works on the case it belongs to |
| `MAJOR_INCIDENT_DECLARED` | An incident is written down as major, or an incident is marked as major afterwards | The IT Officers and the Institution Administrators |
| `MAJOR_INCIDENT_RESOLVED` | A major incident is resolved | The same |
| `ACTION_ASSIGNED` | Somebody is given something to do about a problem, or it is handed on to them | That person |
| `PROCUREMENT_SUBMITTED` | A procurement request is handed in | Whoever takes the first step: the managers of its department, or the Institution Administrators where the department has nobody who can decide |
| `PROCUREMENT_DEPARTMENT_APPROVED` | The department approves a request | The Institution Administrators |
| `PROCUREMENT_APPROVED`, `PROCUREMENT_REJECTED`, `PROCUREMENT_RETURNED` | A request has its final approval, is rejected, or is sent back to be changed | Whoever wrote it |
| `PROCUREMENT_RECEIVED` | What was ordered arrives | Whoever wrote it |

- **"IT Officers" means the role, not everyone who is permitted.** An Institution
  Administrator may work on cases too, but the queue of new cases is not their daily work, so
  they are not written to about every one. The same goes for the reminders below that name a
  role.
- Whoever wrote a procurement request is never among those told to decide it, as they may
  not. They hear of the final decision, not of the department's approval in between.
- A case moved by a transfer (to `DISPATCHED`, `RECEIVED`, `RETURNED`) tells whoever reported
  it; whoever works on it hears from the transfer itself.
- **Something to do about a problem can be given to any member, also to one who may not open
  problems.** They are told all the same, because it is theirs to do. The notification then
  says what is asked and by when, and of the problem only its number.
- A notification is written in the same step as the thing it tells of: it exists exactly when
  that thing happened.

**Reminders**

Once a day (06:00, Sri Lanka time, unless set otherwise) CivicDesk looks at what is waiting in
every institution in use. A reminder has `"reminder": true` and no `actor`.

| `kind` | What is waiting | Who is reminded |
|---|---|---|
| `CASE_STALE` | An open case on which nothing has happened for 7 days: no move, comment, letter, transfer or anything else on its timeline | Whoever works on it. The IT Officers if nobody does, or if that person no longer works here |
| `PROCUREMENT_DECISION_WAITING` | A procurement request that has waited 3 days for its next decision | Whoever is to take that step |
| `PROCUREMENT_ORDER_OVERDUE` | An order whose expected day has passed and that has not arrived | IT Officers and Asset Managers |
| `ACTION_DUE_SOON` | Something to do about a problem that is due tomorrow | Whoever is to do it |
| `ACTION_OVERDUE` | Something to do about a problem that was due before today | Whoever is to do it |
| `TRANSFER_NOT_RECEIVED` | An item that left 7 days ago and has not been received | Whoever asked for the transfer |
| `WARRANTY_ENDING` | An asset whose warranty ends within 30 days. Disposed and withdrawn assets are left out | Asset Managers |

- **A reminder is not repeated every morning.** The same person is reminded of the same thing
  about the same record once, and again after 7 days if it is still waiting. A warranty that
  ends in 30 days is therefore brought up a few times before it ends.
- A case counts as open until it is `CLOSED` or `CANCELLED`; a resolved case that nobody
  closes is brought up too.
- An order without an expected day is never late.
- The waiting periods are the same for every institution. Whoever runs the system can change
  them, and the time of day, in its settings (`CIVICDESK_REMINDERS_CRON`,
  `…_DECISION_WAIT_DAYS`, `…_STALE_CASE_DAYS`, `…_TRANSFER_WAIT_DAYS`,
  `…_WARRANTY_NOTICE_DAYS`, `…_REPEAT_AFTER_DAYS`); a time of `-` switches reminders off.
- An institution that is suspended or deactivated is not looked at.

Not offered: email or SMS, switching kinds of notification off, live push to the browser (a
screen asks for `unread-count`), and telling a superior when something stays undone.

Error codes: `notification.not-found`, `request.invalid-sort`.

## Reports

Under `/api/v1/institutions/{institutionId}/reports`. Numbers for those who run IT and the
institution. Nothing is stored for them: every report is counted from the records at the
moment it is asked for, so it is never out of date.

| Method and path | Report |
|---|---|
| `GET /overview` | The headline numbers right now, for a first screen |
| `GET /cases?from=&to=&departmentId=&locationId=` | Pending and completed cases |
| `GET /repair-turnaround?from=&to=&departmentId=&locationId=` | How long repairs take |
| `GET /breakdowns?from=&to=&departmentId=&locationId=` | What breaks, where, and which assets most often |
| `GET /workload?from=&to=` | Who has how much work |
| `GET /assets?departmentId=&locationId=` | The asset inventory as it is today |
| `GET /maintenance?from=&to=&departmentId=&locationId=` | Maintenance work and what it cost |

**Every report can be downloaded as a CSV file** by putting `.csv` after its name
(`GET /cases.csv?from=…`), with the same parameters, the same rules and the same numbers.

**Who gets which report**

`institution.report.view` opens the reports. Every role has it except ordinary staff. Which
reports a member then gets follows one rule: **a report never counts records its reader could
not open.**

| Report | Sees every case / the whole register | Sees only their department's | Otherwise |
|---|---|---|---|
| `cases`, `repair-turnaround`, `breakdowns` | The whole institution (`institution.case.view-all`) | Their own department (`institution.case.view-department`) | `403 report.not-allowed` |
| `workload` | The whole institution | `403 report.not-allowed`: it is about the IT staff as a whole | `403 report.not-allowed` |
| `assets` | The whole institution (`institution.asset.view`) | Their own department, **without money or warranties** (`institution.asset.view-department`) | `403 report.not-allowed` |
| `maintenance` | The whole institution (`institution.asset.view`) | `403 report.not-allowed`: maintenance records are not open to them | `403 report.not-allowed` |
| `overview` | Everyone with the permission, each part only if they see that kind of record | | |

In roles: the Institution Administrator and the IT Officer get every report for the whole
institution. The Asset Manager gets `assets`, `maintenance` and the overview. A Department
Manager gets `cases`, `repair-turnaround`, `breakdowns`, `assets` and the overview, for the
department they are placed in.

- A reader limited to their department gets that department **without asking**, and
  `scope.department` says so. Asking for another one is `403 report.other-department`; it is
  not quietly swapped for their own.
- A Department Manager placed in no department has nothing to be shown: `403
  report.not-allowed`.
- Someone who sees only their department's equipment is shown what each piece is and where,
  not what it cost or how long its warranty runs. The `assets` report therefore gives them
  counts only: every `purchaseValue`, `withoutCost` and `warranty` is `null`.

**Period and narrowing**

- `from` and `to` are days (`2026-12-01`), **both included**, and begin and end where the
  system keeps time (Sri Lanka). Without `to` the period ends today; without `from` it is the
  30 days up to its last day. So with neither, a report covers the last 30 days.
- A period covers 366 days at most: `400 report.period-too-long`. A period that ends before it
  begins is `400 report.invalid-period`.
- `departmentId` and `locationId` narrow a report to one department, one location, or both. An
  id that is no department or location of this institution is `400 report.unknown-department`
  or `400 report.unknown-location`.
- Every report says what it covers: `period`, and `scope` with the `department` and `location`
  it was narrowed to (`{ "id", "code", "name" }`, or `null` for "not narrowed").

**Lines**

Reports are made of lines, and a line says what it is about twice: `key` is for programs (the
name the API has for a stage or kind, or the id of a department or location) and `name` is for
people (`Awaiting approval`, `Finance Division`). Both are `null` on the line for records that
have none, such as cases of no department. Within a report the lines come **with the most
first**, then by name, and only what there is something to count for is listed.

**Cases** (`GET /cases`)

```json
{
  "period": { "from": "2026-11-25", "to": "2026-12-24" },
  "scope": { "department": null, "location": null },
  "totals": { "opened": 6, "closed": 2, "openNow": 3 },
  "byStatus": [ { "key": "REPORTED", "name": "Reported", "count": 2 } ],
  "byType": [ { "key": "SERVICE_REQUEST", "name": "Service request", "opened": 5, "closed": 1, "openNow": 3 } ],
  "byCategory": [ … ], "byPriority": [ … ], "byDepartment": [ … ], "byLocation": [ … ],
  "openByAge": { "underSevenDays": 3, "sevenToThirtyDays": 0, "overThirtyDays": 0 }
}
```

- `opened` counts cases **reported in the period**, whatever became of them. `closed` counts
  cases **closed in the period**, whenever they were reported. A cancelled case is never
  "closed".
- `openNow` is about this moment, not the period: every case that is neither closed nor
  cancelled. `byStatus` and `openByAge` split those up, by stage and by how long ago they were
  reported.

**Repair turnaround** (`GET /repair-turnaround`)

```json
{
  "period": { … }, "scope": { … },
  "overall": { "closed": 3, "averageDays": 5.0, "medianDays": 4.0, "longestDays": 10.0 },
  "byCategory": [ { "key": "PRINTER", "name": "Printer", "closed": 2, "averageDays": 7.0, "medianDays": 7.0, "longestDays": 10.0 } ]
}
```

- Counts **equipment repairs closed in the period**, from the moment they were reported to the
  moment they were closed, in days with one decimal. Service requests, cancelled cases and
  repairs still open are left out.
- The median is the middle one: half took less, half took more. It says more than the average
  when one repair dragged on for months.
- When nothing was closed the three figures are `null`, not `0`: no repairs took no time.

**Breakdowns** (`GET /breakdowns`)

`repairs` is how many equipment repairs were reported in the period, leaving out those that
were cancelled; `byCategory`, `byDepartment` and `byLocation` split them up
(`{ "key", "name", "count" }`). `mostRepaired` names the ten assets they named most often, the
most first: `{ "asset": { "id", "assetNumber", "description" }, "repairs": 2 }`. A repair that
names no asset counts everywhere but there.

**Workload** (`GET /workload`)

```json
{
  "period": { … },
  "members": [ { "member": { "membershipId": "…", "displayName": "Nimal Silva", "active": true },
                 "openNow": 4, "closed": 7, "averageDaysToClose": 2.5 } ],
  "unassigned": { "openNow": 1, "closed": 0 }
}
```

- `openNow` is the open cases a person has at this moment. `closed` is the cases closed in the
  period that were theirs when they were closed, and `averageDaysToClose` how long those took
  from being reported (`null` if they closed none).
- **Everyone who may work on cases is listed, also with nothing**: who has no work is part of
  the picture. Someone who no longer works here but still has cases is listed too, with
  `"active": false`.
- `unassigned` is the cases nobody was given.

**Assets** (`GET /assets`)

```json
{
  "asOf": "2026-12-24",
  "scope": { … },
  "totals": { "inRegister": 3, "disposed": 1, "purchaseValue": 400000.50, "withoutCost": 1 },
  "byStatus": [ { "key": "IN_USE", "name": "In use", "assets": 1, "purchaseValue": 250000.00 } ],
  "byCategory": [ … ], "byCondition": [ … ], "byDepartment": [ … ], "byLocation": [ … ],
  "warranty": { "soonDays": 30, "expired": 1, "endingSoon": 1, "later": 0, "notRecorded": 1 }
}
```

- The register as it is today; there is no period. `inRegister` is what the institution has:
  in use, in store or under repair. **Everything below `totals` is about those.** Disposed
  assets are counted once, in `totals.disposed`, and assets entered by mistake nowhere.
- `purchaseValue` adds up the purchase costs that are written down. `withoutCost` says how
  many assets have none, so that the value is not taken for more than it is.
- An asset belongs to the department it is given out to **now** (`null` if to none) and to the
  location it is kept at now.
- `warranty.endingSoon` looks as far ahead as the warranty reminders do (`soonDays`).

**Maintenance** (`GET /maintenance`)

`totals` is `{ "records", "cost", "withoutCost" }` for the work done in the period (by the day
it was done, both ends included); `byKind`, `byCategory`, `byDepartment` and `byLocation`
split it up (`{ "key", "name", "records", "cost" }`). Withdrawn records are left out. The
department and location are those the asset is with today, not when the work was done.

**Overview** (`GET /overview`)

```json
{
  "asOf": "2026-12-24T06:10:08Z",
  "cases": { "department": null, "open": 14, "unassigned": 2, "awaitingApproval": 1 },
  "assets": { "department": null, "inRegister": 120, "underRepair": 3, "warrantyEndingSoon": 4 },
  "transfers": { "waitingToLeave": 1, "onTheWay": 2 },
  "incidents": { "current": 1, "major": 0 },
  "procurement": { "department": null, "awaitingDecision": 2, "awaitingOrder": 1, "awaitingDelivery": 3 }
}
```

- **A part is `null` for a reader who may not see that kind of record**, so one request serves
  everyone: an Asset Manager gets no `cases` and no `transfers`.
- Where a part has a `department`, its numbers are that department's only. A Department
  Manager gets `cases`, `assets` and `procurement` for their own department, with
  `assets.warrantyEndingSoon` `null`.
- `incidents` is what every member is shown anyway: what is disrupted right now.

**CSV files**

- `text/csv` in UTF-8, sent as a download. The file is named after the report, what it was
  narrowed to and the days it covers: `civicdesk-cases-FIN-2026-11-25-to-2026-12-24.csv`.
- A report's parts go under each other in one table, with the part named in the first column,
  so that a spreadsheet can filter on it:

  ```
  Group,Item,Opened,Closed,Open now
  Total,All cases,6,2,3
  Type,Service request,5,1,3
  Department,Administration,4,1,2
  Department,(none),1,0,1
  ```

- Names are written as people read them (`Service request`), and `(none)` stands for records
  without a department, location or assignee.
- A name that begins like a formula (`=`, `+`, `-`, `@`) gets an apostrophe in front, so that a
  spreadsheet does not run a department called `=HYPERLINK(…)`.
- What the reader may not know is simply not in their file: a Department Manager's
  `assets.csv` has no money in it.

Not offered: charts (a screen draws them from these numbers), PDF or Excel files, reports sent
by email on a schedule, reports about procurement spending, incident downtime or letters, and
reports put together by the user.

Error codes: `report.not-allowed`, `report.other-department`, `report.invalid-period`,
`report.period-too-long`, `report.unknown-department`, `report.unknown-location`.

## Audit log

Who did what in the institution, and when. All paths are under
`/api/v1/institutions/{institutionId}`.

`institution.audit.view` opens it, and only the Institution Administrator has it: the log
tells of every record and every person, so it is for whoever may see all of them and answers
for the institution. It can be read and downloaded. **There is no request that changes or
removes a line**, and the database would refuse one.

| Request | What it does |
|---|---|
| `GET /audit-log` | The log, newest first, in pages (50 lines unless `size` says otherwise) |
| `GET /audit-log.csv` | The same search as a file for a spreadsheet, newest first |

Both take the same narrowing, all optional and combined with "and":

| Parameter | Narrows to |
|---|---|
| `from`, `to` | Days in Sri Lanka time, both included. Either may be left out |
| `actor` | What one person did: their membership id |
| `area` | One kind of thing: `MEMBER`, `STRUCTURE`, `CASE`, `LETTER`, `TRANSFER`, `ASSET`, `INCIDENT`, `PROBLEM`, `PROCUREMENT`, `REPORT`, `AUDIT` |
| `action` | One kind of action, as it stands in the log: `STATUS_CHANGED` |
| `subjectId` | Everything done to one record: the id of the case, letter, member and so on |

`sort=occurredAt,asc` turns the order round; nothing else can be sorted by
(`400 request.invalid-sort`).

```json
{
  "id": "0199…",
  "occurredAt": "2026-12-24T06:58:00.123456Z",
  "actor": { "membershipId": "0199…", "displayName": "Nimal Silva" },
  "area": "CASE",
  "areaLabel": "Cases",
  "action": "STATUS_CHANGED",
  "subject": { "id": "0199…", "reference": "IT-2026-0042" },
  "summary": "Status changed: Reported to In progress. Looking at it now"
}
```

- `actor` is `null` for what the platform's administration did: inviting the institution's
  administrator. Everything else has a member's name on it, also after they have left.
- `subject` is the record the thing was done to, with `reference` the way people quote it: a
  case, letter, transfer, asset, incident, problem or request number, a member's email, a
  department's or location's code. For a downloaded report `id` is `null` and `reference` is
  the report's name; for a download of the log itself `subject` is `null`.
- `summary` is a sentence: the action in words, then what there is to add (the stages a
  record moved between, the note that was given, the names before and after). It is cut at
  1000 characters.

What is written down:

| Area | Actions |
|---|---|
| `MEMBER` | `INVITED`, `JOINED` (the person accepting: their own doing), `ROLES_CHANGED` and `PLACEMENT_CHANGED` (each with before and after, and only if it changed), `SUSPENDED`, `REINSTATED`, `REMOVED` |
| `STRUCTURE` | `DEPARTMENT_CREATED`, `DEPARTMENT_CHANGED`, `DEPARTMENT_DEACTIVATED`, `DEPARTMENT_REACTIVATED`, and the same four for `LOCATION_` |
| `CASE`, `LETTER`, `TRANSFER`, `ASSET`, `INCIDENT`, `PROBLEM`, `PROCUREMENT` | Every entry of the record's own history, under the same name it has there (`REPORTED`, `STATUS_CHANGED`, `ASSIGNED`, `COMMENT`, `FILE_ADDED`, `DISPATCHED`, …), written in the same transaction. Approvals are among them |
| `LETTER`, `TRANSFER`, `PROCUREMENT` | `FILE_DOWNLOADED`: somebody took a scanned copy, with the file's name |
| `REPORT` | `REPORT_DOWNLOADED`: a report taken as a CSV file, with what it was narrowed to |
| `AUDIT` | `LOG_DOWNLOADED`: the log itself taken as a file, with how many lines and what it was narrowed to |

- **What was refused leaves no line.** A line exists exactly when the thing happened: both
  are one transaction.
- **Looking is not written down, taking is.** Opening a record, a list, a report or the log
  on screen leaves nothing; a file leaving the application does.
- The record's own history (a case's timeline, an asset's story) is unchanged and still the
  place to read one record's story. The log says the same across all of them.
- The log starts when this was installed. What happened before is in each record's history.
- `audit-log.csv` has the columns When (Sri Lanka time), Who, Area, Action, Record, What
  happened. It holds at most 10 000 lines; a search that finds more is refused
  (`400 audit.download-too-large`) and has to be narrowed.

Error codes: `audit.invalid-period`, `audit.download-too-large`.

## Platform audit log

For Platform Administrators (`platform.audit.view`): what belongs to no institution.
`GET /api/v1/platform/audit-log`, newest first, in pages.

| Parameter | Narrows to |
|---|---|
| `from`, `to` | Days in Sri Lanka time, both included |
| `action` | One of the actions below |
| `subjectId` | One account or institution, by id |
| `reference` | One account by its email, or one institution by its code |

```json
{
  "id": "0199…",
  "occurredAt": "2026-12-24T06:58:00.123456Z",
  "actor": { "id": "0199…", "email": "kamala@bor.lk", "displayName": "Kamala Perera" },
  "action": "SIGNED_IN",
  "subject": { "type": "ACCOUNT", "id": "0199…", "reference": "kamala@bor.lk" },
  "summary": "Signed in",
  "ipAddress": "203.0.113.7"
}
```

| Action | When |
|---|---|
| `SIGNED_IN`, `SIGNED_OUT` | Somebody signed in or out. A session that simply runs out leaves no line |
| `SIGN_IN_FAILED` | Wrong password, unknown address or disabled account. `actor` is `null`: nobody was signed in |
| `SIGN_IN_BLOCKED` | The fifth wrong password in a row: the address is locked for a while. Written once; the attempts turned away while it stays locked are not |
| `INSTITUTION_CREATED`, `INSTITUTION_CHANGED`, `INSTITUTION_ACTIVATED`, `INSTITUTION_SUSPENDED`, `INSTITUTION_REINSTATED`, `INSTITUTION_DEACTIVATED` | What a Platform Administrator did to an institution, with the reason where one was given |
| `ADMINISTRATOR_INVITED` | A Platform Administrator invited an institution's administrator. The institution's own log has it too |

- `ipAddress` is given for signing in and out only.
- **A sign-in for an address no account has is recorded without the address** (`subject` is
  `null`). People type passwords into the wrong box.
- **Sign-ins are not shown to institutions.** One person can belong to several, and when they
  signed in is not one institution's to know about another's member.
- Nothing done inside an institution is in this log, and a Platform Administrator cannot read
  an institution's log.

## Members

Under `/api/v1/institutions/{institutionId}/members`. Reading needs `institution.member.view`
(Institution Administrators, IT Officers, Department Managers); changing needs
`institution.member.manage` (Institution Administrators). A member is identified by their
membership `id`.

| Method and path | Purpose |
|---|---|
| `GET /?status=&role=&departmentId=&locationId=&page=&size=&sort=` | List members. Removed members are left out unless `status=REMOVED`. Sortable by `createdAt`, `status`. |
| `GET /{id}` | Get one member: name, email, status, roles, department, location. |
| `POST /invitations` | Body: `{"email", "displayName", "roles": [...], "departmentId", "locationId"}`. Invites a person and returns the one-time token. Inviting someone who has not accepted, or who was removed, issues a new token and sets their roles and placement afresh. |
| `PUT /{id}` | Body: `{"roles": [...], "departmentId", "locationId"}`. Sets exactly these roles and this placement; whatever is left out is cleared. At least one role. |
| `POST /{id}/suspend` | `ACTIVE` → `SUSPENDED`. The member is locked out on their next request. |
| `POST /{id}/reinstate` | `SUSPENDED` → `ACTIVE`. |
| `POST /{id}/remove` | Any status → `REMOVED`. Withdraws all roles, clears the placement, and cancels a pending invitation. The record is kept. |

Rules:

- **An institution always keeps a working administrator.** A change that would leave no
  `ACTIVE` member holding `INSTITUTION_ADMIN` is refused (`membership.last-administrator`).
  An administrator who has been invited but has not accepted does not count.
- Nobody can suspend or remove themself (`membership.cannot-change-own-status`).
- A member can be placed only in a department and location of their own institution that
  are still active. One from another institution answers `404`, like a made-up id.
- Roles are never erased. Taking one away records when and by whom.

Other error codes: `membership.not-found`, `membership.removed`,
`membership.invalid-status-transition`, `department.inactive`, `location.inactive`.

Not offered yet: searching members by name or email, and sorting by name. Member lists can be
filtered by status, role, department and location.

## Departments and locations

Under `/api/v1/institutions/{institutionId}/departments` and `.../locations`. Both work the
same way. Reading needs `institution.structure.view` (every role has it); changing needs
`institution.structure.manage` (Institution Administrators).

| Method and path | Purpose |
|---|---|
| `POST /` | Create. Department: `code`, `name`, optional `nameSi`, `nameTa`. Location adds `type` (required), `address`, `district`, `contactPhone`. |
| `GET /?active=&q=&page=&size=&sort=` | List. `active=true` or `false` narrows to those in use or not; `q` matches text in the name or code. Sortable by `code`, `name`, `createdAt`, `updatedAt`. |
| `GET /{id}` | Get one. |
| `PUT /{id}` | Replace the details. Needs `version`. |
| `POST /{id}/deactivate` | Mark as no longer in use. Nothing is ever deleted. |
| `POST /{id}/reactivate` | Bring back into use. |

A code is unique within its institution, not across institutions. A department or location
of another institution answers `404`, exactly as if it did not exist.

Error codes (the same set with `location.` in place of `department.`):
`department.not-found`, `department.code-already-exists`, `department.stale-version`,
`department.already-inactive`, `department.already-active`.

## Request tracing

Every response carries `X-Request-Id`. A client may send its own (letters, digits, `.`, `_`,
`-`, up to 64 characters); anything else is replaced with a generated value.
