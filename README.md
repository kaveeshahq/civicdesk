# CivicDesk

A multi-institution platform for government IT service requests, equipment repair and
transfer, asset lifecycle and official correspondence tracking.

CivicDesk does not replace official letters or approved administrative procedures. It gives
the work around them one searchable, traceable record: what was reported, which letter was
sent, where the equipment is now, who is responsible, and what happens next.

The full background and roadmap are in the
[project blueprint](docs/CivicDesk_Project_Blueprint.md).

> All data in this repository is fictional. It contains no real institutional records.

## Status

The project is built backend-first, one phase at a time. The backend and the frontend are
complete. What is left is putting it on a server for others to use (deployment).

| Phase | Scope | State |
|---|---|---|
| 1 | Backend foundation: project, database roles, security baseline, error handling, API docs | Done |
| 2 | Institution management, Platform Administrator sign-in, and institution isolation | Done |
| 3A | Session sign-in with CSRF protection and login throttling | Done |
| 3B | Memberships and roles, inviting the first Institution Administrator, entering an institution | Done |
| 3C | Departments and locations | Done |
| 3D | Institution administration: inviting staff, assigning roles, department and location | Done |
| 4A | IT cases: reporting, finding and correcting them, with case numbers | Done |
| 4B | Assigning cases and moving them through their stages, with approval | Done |
| 4C | Comments, the next-action note and the case timeline | Done |
| 5A | The correspondence register: entering, finding and correcting official letters | Done |
| 5B | Linking letters to cases, sending and withdrawing them | Done |
| 5C | Scanned copies of letters | Done |
| 6A | Equipment transfers: asking for them, finding and correcting them, with transfer numbers | Done |
| 6B | Dispatch and receipt, where an item is now, cancelling and withdrawing, transfers that belong to cases and move them forward | Done |
| 6C | Sending an item back, handing it back to its user, and scans of the handover note | Done |
| 7A | The asset register: entering equipment, finding and correcting it, purchase and warranty details, the Asset Manager role | Done |
| 7B | Who holds an asset (a person, a department or both) and since when, moving it, its status and condition, disposal, "my equipment" for staff and the department's equipment for Department Managers | Done |
| 7C | Cases and transfers that name an asset, the asset following its transfers, maintenance records and the service history of each asset | Done |
| 8A | Incidents: disruptions that affect many people, their stages, progress updates and downtime, the cases that are part of them, and "what is down right now" for every member | Done |
| 8B | Problems: the cause behind repeated trouble, the incidents and cases it is behind, known issues with what to do meanwhile, corrective actions (what, who, by when), and where trouble repeats | Done |
| 8C | Procurement requests: what is wanted item by item, why and for which department, the quotations suppliers gave with their scanned copies, the recommended quotation, drafts and handing in | Done |
| 8D | Procurement approval in two steps (department, then institution; nobody approves their own request), rejecting and sending back, ordering, receiving and closing, and entering what arrived in the asset register | Done |
| 8E | Notifications and reminders: an inbox for every member, being told when something happens to a record you have to do with, and a daily reminder of what has waited too long | Done |
| 8F | Reporting: an overview, pending and completed cases, repair turnaround, breakdowns, the asset inventory, maintenance and IT workload, each for the whole institution or one department as the reader may see, and each as a CSV download | Done |
| 8G | Audit: one log per institution of who did what and when (every record's history, members and roles, departments and locations, files and reports taken out), searchable and downloadable by the administrator and changeable by nobody; and a platform log of sign-ins and platform actions | Done |
| 9A | Frontend foundation: the look, signing in and out, accepting an invitation, choosing and switching institution, a menu that fits each role, the notification bell and inbox, light and dark, phone screens | Done |
| 9B | Admin console: the Platform Administrator creates institutions, invites their administrators, switches them on, suspends, reinstates and closes them; an institution's administrator manages people (invite, roles and placement, suspend, reinstate, remove), departments and locations | Done |
| 9C | Cases and the home page: reporting a problem in a minute, the list with quick views and filters, the page of a case with its progress line, next steps, approval, assigning, comments and history; a home page that fits each role | Done |
| 9D | Letters and equipment transfers: the register of letters that came in and went out, with scanned copies; recording that a letter was sent; transfers with "Where is it now?" and the steps asked for, left, arrived, sent back; both shown on the case they belong to, which follows its equipment by itself | Done |
| 9E | Assets: the register that opens on what the institution has now; a short entry form with "enter another"; the page of an asset that starts with "Who has it, and where is it?"; giving, taking back, moving, repair, condition, disposal; the work done on it and its whole story; "My equipment" for everyone and the department's equipment for its manager | Done |
| 9F-1 | Incidents, service status and problems: a "Service status" page for everyone, with a notice at home and in the report form while something is disrupted; incidents for IT staff, from a short form through "one button for the next step" to closed, with updates, cases and a timeline in sentences; problems with their progress, corrective actions, "Where trouble repeats" and "Actions still to do" | Done |
| 9F-2 | Procurement: a list that opens on what is still open, with views for what waits for a decision, is to be ordered and is on order; a request written as a draft with rows that add themselves up; quotations with their scanned copies, the cheapest marked and a reason asked for going with another; a clear box for whoever's turn it is to approve, send back or reject; recording the order and the delivery; entering what arrived in the asset register piece by piece; starting a request from a case or an asset. The backend gained two list filters (`open`, `awaitingDecision`) | Done |
| 9G-1 | Reports: one page with a tab per report (cases, repair times, breakdowns, workload, assets, maintenance), only the tabs a role opens; a period chosen in one click or by hand, and a department and location to narrow to, all kept in the address; headline numbers, simple bar charts with the numbers written on them, and the same numbers as a table; every report as a CSV file. The backend is unchanged | Done |
| 9G-2 | Audit logs and polish: the institution's log for its administrator (who did what and when, newest first, each line a sentence with a link to its record; narrowed by period, person and area; "everything done to this record" one click away; the same search as a CSV file) and the platform's log for the Platform Administrator (sign-ins, failed and blocked sign-ins, what was done to institutions); cancel questions whose way out says what is kept ("Keep the request"); an address that leads nowhere says "We could not find that page". The backend is unchanged | Done |

## Technology

- Java 25, Spring Boot 4.2 (Spring MVC, Spring Security, Spring Data JPA), Maven
- PostgreSQL 18, Flyway migrations
- S3-compatible object storage for uploaded files (RustFS in local development)
- JUnit, Testcontainers, Spring Modulith (module boundary verification)
- Frontend: Next.js 16 (App Router), TypeScript, Tailwind CSS, shadcn/ui, TanStack Query,
  React Hook Form with Zod; Vitest and Playwright for its tests

## Repository layout

```
backend/          Spring Boot application (modular monolith)
frontend/         Next.js application (see frontend/README.md)
infrastructure/   Docker and deployment files
docs/             Blueprint, architecture decisions, API conventions
```

## Running locally

You need JDK 25 and Docker. Maven is not required; the project uses the Maven Wrapper.

1. Create your local settings and choose your own passwords:

   ```
   cp .env.example .env
   ```

   The file also holds the email and password of the first Platform Administrator. That
   account is created the first time the backend starts against an empty database.

   If you already have a `.env` from an earlier phase, copy the `CIVICDESK_STORAGE_...` lines
   from `.env.example` into it. The backend does not start without them.

2. Start PostgreSQL and the file storage:

   ```
   docker compose up -d
   ```

3. Start the backend with the `local` profile:

   ```
   cd backend
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=local
   ```

   On Windows PowerShell use `.\mvnw.cmd` in place of `./mvnw`.

4. Check it is up:

   - Health: <http://localhost:8080/actuator/health>
   - API documentation: <http://localhost:8080/swagger-ui.html> (local profile only)

5. Try it on the Swagger page:

   1. Under **Sign-in**, run **Get a CSRF token**.
   2. Run **Sign in** with the administrator email and password from your `.env`.
   3. Under **Institutions**, create one, for example
      `{"code": "BOR", "name": "Bureau of Rehabilitation", "type": "STATUTORY_BODY"}`.

   The browser keeps the session cookie, and the page sends the CSRF token for you.

6. Start the frontend (needs Node.js 22.12 or newer):

   ```
   cd frontend
   npm install
   npm run dev
   ```

   Open <http://localhost:3000> and sign in with the administrator from your `.env`. More in
   the [frontend README](frontend/README.md).

Troubleshooting:

- "CivicDesk needs JDK 25 or newer": your `JAVA_HOME` points at an older JDK.
- "password authentication failed": a database password is missing from `.env`, or was
  changed after the database was first created. Passwords are set only when the data volume
  is created; `docker compose down -v` removes the volume (and all local data) so that they
  are set again.
- "The file storage could not be reached": the storage container is not running, or the
  `CIVICDESK_STORAGE_...` lines are missing from `.env` or differ from the ones the container
  was started with. `docker compose up -d` starts it; `docker compose ps` shows its state.
- The administrator in `.env` is created only on the very first start. Changing those two
  lines later has no effect.

## Tests

```
cd backend
./mvnw test      # unit and web tests, no Docker needed
./mvnw verify    # also runs integration tests against PostgreSQL and file storage in Docker
```

```
cd frontend
npm run typecheck && npm run lint && npm test    # no backend needed
npm run e2e      # browser tests against a running backend, see frontend/README.md
```

## How institution data is kept separate

Each institution's records are isolated from every other institution's, in two layers:

- The application adds the current institution to every query automatically.
- PostgreSQL row-level security refuses rows belonging to another institution, even if
  application code is wrong.

The backend connects to the database with a restricted account and will not start if that
account is powerful enough to bypass these rules. A Platform Administrator manages
institutions but has no access to the records inside them.

Automated tests prove this against a real PostgreSQL: one institution cannot list, load,
change or insert another institution's records, through the application or through plain SQL.

## Documentation

- [Architecture decisions](docs/architecture/decisions.md)
- [Database schema](docs/database/schema.md)
- [API conventions and endpoints](docs/api/conventions.md)
- [Frontend](frontend/README.md)
