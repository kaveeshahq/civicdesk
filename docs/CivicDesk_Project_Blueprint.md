# CivicDesk

## Government IT Service, Asset Lifecycle, and Correspondence Management Platform

> **Project Blueprint and Backend-First Development Plan**\
> Version: 1.0\
> Project type: Full-stack software engineering portfolio project with
> potential institutional use\
> Architecture: Multi-tenant modular monolith\
> Development approach: Backend-first

------------------------------------------------------------------------

## 1. Project Origin and Story

CivicDesk originated from a real institutional IT workflow observed at
the Bureau of Rehabilitation (BOR), Sri Lanka.

The project is not intended to replace the institution's official letter
process. Official letters remain part of the administrative and
accountability process. CivicDesk is intended to digitize and coordinate
the workflow around those letters.

### 1.1 The real-world example that inspired CivicDesk

A computer at the Polonnaruwa Rehabilitation Centre stopped working on
November 11.

On November 19, the Head Office sent an official letter asking the
centre to send the computer to Head Office for inspection.

The process may then involve:

1.  Reporting the equipment breakdown.
2.  Preparing and sending an official letter.
3.  Waiting for the equipment to be dispatched.
4.  Recording receipt of the equipment at Head Office.
5.  Inspecting and diagnosing the issue.
6.  Obtaining quotations or repair approvals when required.
7.  Carrying out the repair.
8.  Returning the equipment to the centre.
9.  Recording the final outcome and closing the case.

The official letter is necessary and must not be replaced by an informal
digital request. However, the status of the complete process can be
difficult to understand if information is spread across letters, calls,
messages, and separate records.

### 1.2 The problem CivicDesk addresses

CivicDesk addresses the difficulty of coordinating institutional IT
operations across departments, offices, centres, and locations when
requests, equipment movements, correspondence, approvals, and follow-ups
are managed through separate channels.

The problem is not that institutions have no process. The problem is
that the process may lack one centralized, searchable, traceable view.

CivicDesk aims to provide:

-   A centralized record of IT service cases.
-   Visibility into the current status and next action.
-   Links between cases and official correspondence.
-   Equipment movement and custody tracking.
-   Asset repair and maintenance history.
-   Responsibility and action history.
-   Reminders for pending actions.
-   Operational reports for IT staff and management.

### 1.3 What CivicDesk is not

CivicDesk is:

-   Not a rehabilitation service management system.
-   Not a replacement for the BOR public website.
-   Not a replacement for official letters or required administrative
    procedures.
-   Not a replacement for an institution's approved document management,
    procurement, financial, or identity system.
-   Not a public directory where anyone can enter an institution's
    workspace.

CivicDesk is an **internal institutional IT service and workflow
platform** that can complement existing government systems.

------------------------------------------------------------------------

## 2. Project Vision

**CivicDesk is a configurable, multi-institution platform for managing
government IT services, equipment lifecycle, official correspondence,
and institutional IT workflows.**

The platform is intended to help government institutions and
public-sector organizations coordinate their internal IT operations
across multiple departments and locations.

The platform should be designed for BOR first as a realistic reference
use case, while keeping the architecture configurable for other
government institutions.

------------------------------------------------------------------------

## 3. Target Institutions and Users

Potential institution types include:

-   Bureau of Rehabilitation and its centres, district offices, and Head
    Office.
-   District Secretariats.
-   Government hospitals.
-   Government schools and education offices.
-   Government ministries and departments.
-   Other public-sector institutions with IT equipment and internal IT
    support responsibilities.

These are potential use cases, not claims that every institution
currently lacks an IT management system.

### 3.1 Example BOR use cases

-   A centre reports a broken computer.
-   Head Office requests the equipment through an official letter.
-   The centre dispatches the equipment.
-   Head Office records receipt and inspection.
-   IT staff record the diagnosis and repair.
-   A quotation or approval is linked when needed.
-   The equipment is returned and the case is closed.
-   Management can view the full case history without manually
    collecting information from multiple sources.

------------------------------------------------------------------------

## 4. Multi-Institution Architecture and Administration

CivicDesk should support multiple institutions in one platform, with
strict separation of institutional data.

### 4.1 Administration levels

#### Platform Administrator

Manages the CivicDesk platform itself.

Responsibilities may include:

-   Creating, approving, activating, suspending, or deactivating
    institutions.
-   Entering institution name, code, and basic details.
-   Assigning the first Institution Administrator.
-   Managing global platform configuration.
-   Monitoring platform health.

A Platform Administrator should not automatically have unrestricted
access to every institution's confidential business records. Platform
administration and institutional data access should be separated.

#### Institution Administrator

Manages one institution's workspace.

Responsibilities may include:

-   Managing institution users.
-   Creating departments and locations.
-   Assigning users to departments and locations.
-   Assigning roles and permissions.
-   Configuring institution-specific workflows and settings.

An Institution Administrator must not manage another institution.

#### IT Administrator / IT Operations Staff

Manages operational IT services, such as:

-   IT cases and assignments.
-   Asset inventory.
-   Equipment transfers.
-   Maintenance.
-   Correspondence associated with IT cases.
-   Operational reports.

#### Department Manager / Approver

Depending on assigned permissions, may:

-   Review requests.
-   Approve or reject requests.
-   Monitor department cases.
-   View relevant reports.

#### Ordinary Staff

May:

-   Submit IT requests.
-   View their own requests.
-   Upload supporting documents.
-   Track request status.
-   Receive notifications.
-   Confirm service resolution when appropriate.

### 4.2 Institution onboarding

Initial onboarding should be controlled by a Platform Administrator:

1.  Platform Administrator creates an institution.
2.  Institution details and unique code are entered.
3.  The first Institution Administrator is assigned.
4.  Institution Administrator configures departments, locations, users,
    and roles.
5.  Staff are invited or registered under the institution's access
    policy.

A self-service institution registration request can be added later, with
approval required before activation.

### 4.3 Admin console, not a separate CMS

A separate CMS is not required for the first version.

CivicDesk should have a protected Administration Console within the same
application. The interface and available functions depend on the
authenticated user's permissions.

Possible protected routes:

-   `/platform-admin/institutions`
-   `/institution-admin/users`
-   `/institution-admin/departments`
-   `/institution-admin/roles`
-   `/institution-admin/workflows`

These are routes within the same frontend and backend, not separate
applications.

------------------------------------------------------------------------

## 5. The 11 CivicDesk Services

All 11 services are part of the long-term product vision. They should be
delivered in phases, not all at once.

### Service 1: IT Service Request Management

**Problem addressed:** IT requests may arrive through phone calls,
email, messages, verbal requests, or direct visits, making them
difficult to prioritize and track consistently.

Services:

-   Computer and printer support requests.
-   Network and internet support.
-   Software installation requests.
-   Email and account-related requests.
-   IT troubleshooting and technical assistance.
-   Request assignment and status tracking.
-   Service history and resolution records.

### Service 2: IT Equipment Repair and Maintenance

**Problem addressed:** Equipment repair can involve multiple letters,
physical transfers, inspections, approvals, and follow-ups.

Services:

-   Equipment breakdown reporting.
-   Repair case management.
-   Equipment transfer tracking between offices.
-   Inspection and diagnosis records.
-   Repair quotations and approval tracking.
-   Repair progress monitoring.
-   Equipment return and handover records.
-   Preventive maintenance scheduling.

### Service 3: Official Correspondence Tracking

**Problem addressed:** Finding the current status of an administrative
process may require manually checking letters and contacting different
offices.

Services:

-   Incoming and outgoing correspondence register.
-   Official letter reference number tracking.
-   Digital attachment storage.
-   Correspondence linked to IT cases.
-   Letter preparation and dispatch tracking.
-   Related letter and document history.
-   Follow-up reminders.

**Important:** CivicDesk tracks correspondence and workflow. It does not
replace official letter requirements or approved document management
systems.

### Service 4: IT Asset Lifecycle Management

**Problem addressed:** Institutions need reliable information about IT
equipment, its location, assigned user, condition, and service history.

Services:

-   Computer, printer, monitor, and network equipment inventory.
-   Asset registration and identification.
-   Asset assignment to employees and departments.
-   Asset movement between locations.
-   Purchase and warranty information.
-   Maintenance and repair history.
-   Asset condition and lifecycle tracking.
-   Asset disposal records.

### Service 5: Equipment Transfer Management

**Problem addressed:** Institutions need to know where equipment is, who
sent it, who received it, and whether it has been returned.

Services:

-   Equipment dispatch records.
-   Transfer request tracking.
-   Dispatch and receipt confirmation.
-   Transfer documentation.
-   Equipment custody records.
-   Return and handover confirmation.

### Service 6: IT Incident and Problem Management

**Problem addressed:** Repeated IT incidents may be handled individually
without identifying their underlying cause.

Services:

-   IT incident recording.
-   Incident categorization and prioritization.
-   Major incident tracking.
-   Root cause analysis.
-   Recurring issue identification.
-   Known issue records.
-   Corrective action tracking.

### Service 7: IT Procurement and Approval Tracking

**Problem addressed:** IT procurement requests may involve multiple
administrative steps and approvals that need to be tracked.

Services:

-   IT equipment purchase requests.
-   Software and license requests.
-   Procurement justification records.
-   Quotation attachment management.
-   Approval workflow tracking.
-   Procurement status monitoring.
-   Link procurement records to assets after purchase.

CivicDesk tracks the process; it does not replace procurement
regulations or financial management systems.

### Service 8: Institutional IT Administration

**Problem addressed:** Managing IT users, departments, locations, and
responsibilities becomes difficult when information is scattered.

Services:

-   Institution and department management.
-   Office and location management.
-   User account administration.
-   Role and permission management.
-   IT staff assignment.
-   Institution-specific settings.
-   Configurable service categories.

### Service 9: IT Operational Reporting

**Problem addressed:** Management needs accurate information about IT
workload, unresolved issues, assets, and service performance.

Services:

-   Pending and completed IT case reports.
-   Repair turnaround time reports.
-   Equipment breakdown reports.
-   Asset inventory reports.
-   Maintenance reports.
-   Department and location-based reports.
-   IT workload and performance dashboards.
-   Exportable administrative reports.

### Service 10: Notifications and Follow-up Management

**Problem addressed:** Cases may remain pending because responsible
officers or offices are not reminded about the next action.

Services:

-   New request notifications.
-   Case assignment notifications.
-   Equipment transfer reminders.
-   Pending approval reminders.
-   Overdue case notifications.
-   Maintenance reminders.
-   Email notifications and activity alerts.

### Service 11: Audit and Accountability

**Problem addressed:** Institutions need to know who performed an
action, when it happened, and what information changed.

Services:

-   User activity logs.
-   Case status change history.
-   Correspondence access and update history where appropriate.
-   Asset assignment history.
-   Approval records.
-   Administrative change logs.
-   User and role activity tracking.

------------------------------------------------------------------------

## 6. Expected Benefits

CivicDesk aims to improve:

-   Visibility of IT operations.
-   Identification of pending actions.
-   Accountability and traceability.
-   Coordination between Head Office and regional locations.
-   Follow-up efficiency.
-   Equipment utilization.
-   IT service and correspondence history.
-   Management reporting.
-   Consistency of IT workflows across locations.

These are intended benefits to validate through requirements gathering
and user feedback.

------------------------------------------------------------------------

## 7. Core Workflow: Polonnaruwa Equipment Repair

This is the first complete end-to-end workflow to implement.

### Example case

-   Case ID: `IT-2026-0042`
-   Location: Polonnaruwa Rehabilitation Centre
-   Asset: Desktop computer
-   Breakdown reported: November 11, 2026
-   Official letter sent: November 19, 2026
-   Letter purpose: Request to send computer to Head Office for
    inspection

### Proposed case stages

`Reported → Letter Prepared → Awaiting Transfer → Dispatched → Received → Under Inspection → Awaiting Approval → Repairing → Returned → Closed`

The actual workflow should be configurable. Not every case will require
every stage.

### Case record should show

-   When the issue was reported.
-   When the letter was prepared and sent.
-   Official letter reference number.
-   Whether equipment was dispatched.
-   Dispatch and receipt dates.
-   Current location and custody.
-   Inspection and diagnosis.
-   Repair or approval status.
-   Responsible officer.
-   Next required action.
-   Related correspondence and attachments.
-   Complete activity timeline.

The system can remind responsible users when a case has been waiting for
dispatch, receipt, approval, or another action for too long.

------------------------------------------------------------------------

## 8. Technology Stack

The stack should support the full 11-service vision while remaining
manageable for a solo developer.

### Frontend

-   Next.js
-   React
-   TypeScript
-   Next.js App Router
-   Tailwind CSS
-   shadcn/ui
-   TanStack Query
-   React Hook Form
-   Zod
-   Recharts
-   Lucide React

### Backend

-   Java 25 LTS
-   Spring Boot 4.2.x, after confirming dependency and deployment
    compatibility
-   Spring MVC
-   Spring Security
-   Spring Data JPA
-   Hibernate
-   Jakarta Bean Validation
-   Flyway
-   Maven
-   Springdoc OpenAPI

### Database

-   PostgreSQL 18
-   Relational data model
-   Database transactions
-   Constraints and indexes
-   Institution-scoped data

### File storage

-   MinIO for local development
-   S3-compatible object storage for deployment
-   PostgreSQL stores file metadata and relationships, not large file
    contents

### Testing

-   JUnit 5
-   Mockito
-   Testcontainers
-   Playwright
-   Postman or Bruno for API testing

### DevOps and deployment

-   Git and GitHub
-   Docker
-   Docker Compose
-   GitHub Actions
-   Linux VPS
-   Caddy reverse proxy
-   HTTPS
-   Automated database and file backups

### Technologies not required initially

Avoid adding these before there is a real need:

-   Microservices
-   Kubernetes
-   Kafka
-   Redis
-   Elasticsearch
-   GraphQL
-   Separate CMS
-   Multiple frontend applications

------------------------------------------------------------------------

## 9. Architecture

### 9.1 Modular monolith

CivicDesk should begin as one backend application organized into
well-defined business modules.

This provides simpler development and deployment while preserving
separation of responsibilities.

Potential backend modules:

-   `institution`
-   `identity`
-   `access-control`
-   `service-desk`
-   `asset-management`
-   `maintenance`
-   `correspondence`
-   `equipment-transfer`
-   `incident-management`
-   `procurement`
-   `workflow`
-   `notifications`
-   `reporting`
-   `audit`

Each module should own its business logic and data access
responsibilities. Avoid placing all logic in a single service or
controller.

Spring Modulith may be considered later to help verify module
boundaries.

### 9.2 Multi-tenant data isolation

Each institution's business records must be scoped to that institution.

Relevant records should include an `institution_id` or an equivalent
secure relationship.

The backend must verify institution access on every relevant request.
Hiding data in the frontend is not security.

Security principles:

-   Institution-scoped authorization.
-   Role-based access control.
-   Permission checks on the backend.
-   Secure authentication.
-   Audit records for sensitive actions.
-   Separation of platform administration and institutional data access.
-   No cross-institution access unless explicitly authorized.

### 9.3 Authentication and authorization

Recommended approach:

-   Spring Security.
-   Secure HttpOnly cookies for browser authentication.
-   BCrypt or Argon2 password hashing.
-   CSRF protection where cookie-based authentication is used.
-   Institution-scoped roles and permissions.
-   OpenID Connect support as a future integration option.

Example user:

``` text
User: IT Officer
Institution: BOR

Roles:
  IT_OFFICER
  ASSET_MANAGER

Permissions:
  ticket.create
  ticket.assign
  asset.view
  asset.update
  maintenance.manage
```

A user may have different roles in different institutions.

### 9.4 Correspondence and file handling

Correspondence records may include:

-   Institution.
-   Related case.
-   Letter type.
-   Letter reference number.
-   Subject.
-   Letter date.
-   Recipient or sender.
-   Storage key.
-   Uploaded by.
-   Created date.

Store files in object storage and metadata in PostgreSQL.

Production file handling should include:

-   Access controls.
-   File size limits.
-   Allowed file types.
-   Malware scanning.
-   Backup and retention policies.
-   Appropriate audit logging.

------------------------------------------------------------------------

## 10. Proposed Repository Structure

Use a monorepo for the initial solo development project.

``` text
civicdesk/
├── frontend/
│   ├── app/
│   ├── components/
│   ├── features/
│   ├── lib/
│   └── types/
├── backend/
│   ├── src/
│   │   ├── main/
│   │   └── test/
│   └── pom.xml
├── infrastructure/
│   ├── docker/
│   ├── caddy/
│   └── scripts/
├── docs/
│   ├── architecture/
│   ├── database/
│   ├── api/
│   └── requirements/
├── docker-compose.yml
├── README.md
└── .github/
    └── workflows/
```

------------------------------------------------------------------------

## 11. Backend-First Development Roadmap

The project should begin with backend planning and implementation.

### Phase 0: Requirements and architecture

Before coding:

1.  Define the first user roles.
2.  Define institution onboarding.
3.  Define the Polonnaruwa repair workflow.
4.  Define case statuses and permitted transitions.
5.  Design the initial ER diagram.
6.  Define API conventions and error responses.
7.  Establish repository and development standards.

Deliverables:

-   Requirements document.
-   Initial ER diagram.
-   Backend module structure.
-   API design notes.
-   GitHub repository.

### Phase 1: Backend foundation

Build:

-   Spring Boot project.
-   Maven configuration.
-   PostgreSQL connection.
-   Flyway migrations.
-   Global error handling.
-   Request validation.
-   Logging.
-   Health endpoint.
-   OpenAPI documentation.
-   Unit test setup.

### Phase 2: Institution management

Build:

-   Institution entity and repository.
-   Institution creation and update.
-   Institution activation and suspension.
-   Institution details and code validation.
-   Platform Administrator authorization.
-   Institution-scoped data foundation.

### Phase 3: Identity and access control

Build:

-   User accounts.
-   Authentication.
-   Roles.
-   Permissions.
-   Institution membership.
-   Department and location relationships.
-   Institution Administrator functions.
-   Backend authorization tests.

### Phase 4: IT service and repair cases

Build:

-   Case creation.
-   Case categories and priorities.
-   Case assignment.
-   Case status transitions.
-   Case comments and activities.
-   Case history.
-   Validation of permitted workflow transitions.

### Phase 5: Correspondence

Build:

-   Incoming and outgoing correspondence records.
-   Letter reference tracking.
-   Case-to-letter relationships.
-   Attachment metadata.
-   Document storage integration.
-   Correspondence history.

### Phase 6: Equipment transfer

Build:

-   Transfer request.
-   Dispatch.
-   Receipt confirmation.
-   Current equipment location.
-   Custody history.
-   Return and handover.

### Phase 7: Asset management

Build:

-   Asset registration.
-   Asset assignment.
-   Asset location.
-   Warranty and purchase details.
-   Maintenance records.
-   Asset service history.

### Phase 8: Remaining services

Expand into:

-   Incident and problem management.
-   Procurement and approval tracking.
-   Notifications and reminders.
-   Reporting.
-   Audit and accountability.

### Phase 9: Frontend integration

Once the core APIs are stable, build the Next.js application:

-   Login.
-   Institution selection.
-   Role-based navigation.
-   Admin console.
-   IT case dashboard.
-   Case details and timeline.
-   Correspondence register.
-   Equipment transfer screens.
-   Asset inventory.
-   Reports.

### Phase 10: Deployment

-   Dockerize frontend and backend.
-   Configure PostgreSQL and object storage.
-   Set up GitHub Actions.
-   Deploy to a Linux VPS.
-   Configure domain and HTTPS.
-   Set up backups.
-   Run end-to-end tests.
-   Publish documentation and demo data.

------------------------------------------------------------------------

## 12. Quality and Testing Requirements

CivicDesk should be treated as a serious engineering project.

Important automated tests include:

-   A BOR user cannot access another institution's cases.
-   A user without permission cannot approve a request.
-   A case cannot transition to an invalid status.
-   Equipment cannot be received before dispatch.
-   Case closure requires the configured conditions.
-   Correspondence is linked to the correct institution and case.
-   Sensitive actions create audit records.
-   File access requires authorization.
-   Institution administrators cannot manage other institutions.

Use fictional demo data in the public portfolio repository.

Do not publish real BOR employee data, internal network information,
credentials, actual asset records, or confidential official
correspondence.

Any real institutional use would require appropriate approval, security
review, hosting decisions, and compliance with relevant government
policies and procedures.

------------------------------------------------------------------------

## 13. GitHub and Portfolio Goals

The public repository should include:

-   Professional README.
-   Project overview and problem statement.
-   Architecture diagram.
-   Database ER diagram.
-   API documentation.
-   Docker Compose setup.
-   CI pipeline.
-   Automated tests.
-   Demo accounts and fictional sample data.
-   Screenshots.
-   Deployment guide.
-   Live demo link when available.

CivicDesk should demonstrate:

-   Full-stack development.
-   Enterprise backend architecture.
-   Multi-tenant security.
-   Relational database design.
-   Workflow and business logic.
-   REST API design.
-   Automated testing.
-   Docker and CI/CD.
-   Production-minded deployment.

------------------------------------------------------------------------

## 14. Final Project Definition

**CivicDesk is a configurable, multi-institution Government IT Service
Management and Asset Lifecycle Platform that digitizes IT service
workflows, equipment repair and transfer processes, official
correspondence tracking, maintenance, procurement coordination,
reporting, and accountability while preserving required official
administrative procedures.**

The first end-to-end feature will be the Polonnaruwa computer repair
workflow.

The project will be developed backend-first using Java, Spring Boot,
PostgreSQL, and a modular monolith architecture, followed by a Next.js
and TypeScript frontend.

The long-term goal is to deliver all 11 services through one secure,
configurable platform that can support BOR and potentially other
government institutions.

------------------------------------------------------------------------

## 15. Immediate Next Steps

Start with the backend, in this order:

1.  Create the GitHub repository `civicdesk`.
2.  Create the Spring Boot backend project.
3.  Set up Java, Maven, PostgreSQL, and Flyway.
4.  Design the first database model for `Institution`.
5.  Implement institution creation and retrieval.
6.  Add Platform Administrator authorization.
7.  Write unit and integration tests.
8.  Document the API.
9.  Continue with users, roles, and institution membership.

**Do not start by building all 11 modules.** Build the foundation
correctly, then add each service as a well-defined module.

CivicDesk is a long-term product and software engineering learning
project. The aim is not merely to finish a CRUD application, but to
build a secure, maintainable, tested, and deployable institutional
platform.
