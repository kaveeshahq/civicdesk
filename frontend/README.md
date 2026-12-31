# CivicDesk frontend

The web application people use: a Next.js app that talks to the CivicDesk backend. It holds
no data and no rules of its own. Every permission is decided by the backend; the app only
avoids showing what a person may not do.

## What is here (Phases 9A to 9G-2)

- Signing in and out
- Accepting an invitation (choosing a password, or joining with an account you already have)
- Choosing the institution to work in, and switching between institutions
- The frame of the app: a menu that shows only what your role allows, on desktop and on a phone
- The notification bell and the notification inbox
- Light and dark appearance
- **The platform console:** the list of institutions with search and a status filter, creating
  and editing an institution, inviting its administrator, switching it on, suspending,
  reinstating and closing it, and the history of its status
- **People:** who is in the institution, with filters; inviting a person, changing roles and
  placement, suspending, reinstating and removing, inviting again when a link got lost
- **Departments and locations:** lists with search, adding, editing, marking as no longer in
  use and bringing back

- **Cases:** reporting a problem or a request in a short form (your own equipment is offered
  to pick from); the list with quick views ("Open", "Assigned to me", "Unassigned", "Waiting
  for approval", "Reported by me", "All"), search and filters; the page of a case with a line
  showing how far it is, buttons for the next sensible steps, approving or refusing a repair,
  taking or handing over a case, the next step in a few words, comments, and its history told
  in sentences
- **A home page that fits the role:** staff get one big "Report a problem" and their own open
  cases; IT staff get the numbers, what is assigned to them and what nobody has taken yet;
  Department Managers get their department's numbers and what waits for their decision
- **Letters:** the register of letters that came in and went out. CivicDesk records a letter,
  it does not write it. Entering one starts with "Did it come in, or is it going out?" and
  then asks only what that kind needs. The list has the views "All", "Incoming", "Outgoing"
  and "Waiting to be sent", search and a date range. An outgoing letter has one next step,
  "Record that it was sent". A wrong entry is withdrawn with a reason, never deleted
- **Scanned copies and papers:** PDF, JPG or PNG up to 10 MB, dragged in, chosen, or
  photographed with a phone. A file opens on the screen and can be downloaded. A wrong file
  is withdrawn with a reason and stays in the list, greyed out
- **Equipment transfers:** the page of a transfer answers "Where is it now?" in one sentence,
  above the steps Asked for, Left, Arrived. The next step is a button ("Record that it left",
  "Record that it arrived", "Send it back"). Each end is one of the institution's locations
  or a place outside, in words. Sending back makes a second transfer, and the two point at
  each other
- **Letters and transfers on the case:** everyone who sees a case sees which letters belong
  to it and where its equipment is. IT staff can open them, link a letter, enter a letter for
  the case and ask for a transfer with the equipment filled in. When the equipment leaves or
  arrives, the case moves on by itself and the screen says so

- **The asset register:** it opens on the equipment the institution has now; what was
  disposed of and entries made by mistake are one click away under "All". Quick views ("In
  use", "In store", "Under repair", "Nobody holds it"), search over the description and every
  number, and more filters. Each row says what it is, who holds it and where it is. Entering
  equipment asks for three things (kind, make and model, where it is kept); "Enter another
  one after this" keeps what a delivery shares
- **The page of an asset** starts with "Who has it, and where is it?" in one sentence. The
  usual steps are buttons ("Give to someone", "Take back"); the rest is under "More actions":
  move, change what it is used for, change condition, correct details, record disposal,
  withdraw the entry. Giving is to a person with an account, a person without one, or a
  department. Below: purchase and warranty in rupees, the work done on it, its whole story
  with links, and the changes to its entry in sentences. A problem can be reported and a
  transfer asked for from there, with the equipment filled in
- **My equipment:** everyone sees what is in their care, where it is and since when, with
  "Report a problem" next to each piece and nothing about cost. A Department Manager also
  sees what the department holds. Staff get a short "Your equipment" box on the home page;
  whoever keeps the register gets its numbers there

- **Service status, for everyone:** what IT staff know to be disrupted right now, where and
  since when, major ones first; or a calm "No known disruptions". While something is
  disrupted, the home page and the "Report a problem" form say so, so that nobody reports it
  a second time
- **Incidents, for IT staff:** the list opens on "Going on now". A short form (what is wrong,
  what kind, how bad, where, since when). The page of an incident starts with how things
  stand ("Down for 1 h 35 min", "Worked again after 3 h") and has one button for the next
  step: "Start looking into it", "It works again with a workaround", "It is put right",
  "Close". Below: what to do meanwhile, the cases that are part of it, the problems behind
  it, the timeline in sentences with a box to add an update. On a case page everyone who
  sees the case sees "Part of an incident"
- **Problems, for IT staff:** the list opens on "Being worked on", with "Known issues" one
  click away. The page of a problem shows how far it is in five steps, the cause, what to do
  meanwhile, and its corrective actions (what, who, by when; "Done" or "Give up"). It cannot
  be called resolved while an action is open, and says so. "Where trouble repeats" points out
  equipment and places that keep having trouble and writes down a problem from them with
  everything filled in; "Actions still to do" lists every open action across all problems
- **Procurement, for those who ask, decide and buy:** the list opens on what is still open,
  with "Waiting for a decision", "To order", "On order", "My requests" and "All" one click
  away; a row says "Your decision is needed" when it is your turn. A request is written as
  a draft: what kind, what is needed and why, for which department, and the items as rows
  (what, how many, estimated price each) with the total adding itself up. "Hand in" is a
  step of its own. On its page: how things stand in one sentence, how far it is in seven
  steps, the quotations (supplier, date, amount, valid until, scanned copies; the cheapest
  is marked, and recommending another asks why), and for whoever's turn it is a box with
  "Approve", "Send back to be changed" and "Reject" that says what is missing when the
  final approval cannot be given yet. After the approval: "Record the order", "Record that
  it arrived", then "Enter in the asset register" piece by piece ("2 of 3 entered"), and
  "Close" with a closing note. A request can be started from a case or from a piece of
  equipment; the case shows its requests, and an asset bought on a request links back to it.
  The home page counts what waits for a decision for those who decide, and what is to be
  ordered and on order for those who look after procurement
- **Reports:** one page with a tab per report: Cases, Repair times, Breakdowns, Workload,
  Assets and Maintenance. A person gets only the tabs their role opens, and a Department
  Manager gets their own department, which the page says ("For Records Branch"). The period
  is one click ("Last 30 days", "Last 90 days", "This year", "Last 12 months") or two days
  chosen by hand; a department and a location narrow a report where it takes them. All of
  it is kept in the address, so a link shows someone else the same numbers. Each report
  reads top to bottom: headline numbers with what was counted in plain words, bar charts
  with the number written at the end of every bar, and the same numbers as a table. A
  report with nothing in it says so instead of drawing empty charts, and a time that does
  not exist is a dash, not a zero. "Most repaired equipment" links to the asset. "Download
  as CSV" gives the report on screen as a file, with the same period and narrowing
- **Audit log (Institution Administrator):** who did what in the institution and when, the
  newest line first, 50 to a page. A line says when, who, in which area, and what happened
  as a sentence, and it links to the record it is about (a department or location leads to
  its list, searched for its code). The log is narrowed by period, person and area, all
  kept in the address. "Everything done to this" on any line shows every line about that
  one record. "Download as CSV" gives the same search as a file; taking it is itself
  written down, and a search with more than 10,000 lines asks to be narrowed first. The
  page says that nothing in it can be changed, and offers nothing that would
- **Platform audit log (Platform Administrator):** sign-ins, failed and blocked sign-ins,
  and what was done to institutions. Trouble at the door stands out by colour and word.
  It is narrowed by period, kind of action, and a whole email or institution code;
  "Everything about this" on a line does the last one for you. An institution's code
  links to the institution. There is no file to download: the backend has none

People who may only look (an IT Officer at the people, everyone at the departments and
locations) get the same screens without the buttons. A member of staff sees a simpler case
page: they can comment, and correct or withdraw their own case until IT staff start on it.
They see the basic facts of the letters and transfers of their case, but cannot open them or
their files.

Every entry of the menu leads to a screen. An address that leads nowhere says "We could not
find that page" and offers the way home, and so does a section a person's role does not open.

A question that asks whether to cancel something never has a button that just says
"Cancel": next to "Cancel the request" stands "Keep the request".

## Running it

You need Node.js 22.12 or newer, and the backend running (see the
[README one folder up](../README.md)).

```
cd frontend
npm install
cp .env.example .env.local     # only needed if your backend is not on localhost:8080
npm run dev
```

Open <http://localhost:3000> and sign in with the Platform Administrator from the backend's
`.env`, or with a member of an institution.

The first build downloads the Inter font, so it needs an internet connection once.

## Settings

| Name | Default | Meaning |
|---|---|---|
| `BACKEND_URL` | `http://localhost:8080` | Where the backend listens. The app passes every request under `/api` on to it, so the browser only ever talks to one address and the sign-in cookie simply works. |
| `NEXT_PUBLIC_SESSION_IDLE_MINUTES` | `30` | How long the backend keeps a session without a request. Keep it equal to the backend's session timeout. |

Both are read **when the app is built** (`npm run build`) or when the dev server starts.
Changing them afterwards needs a new build.

## Commands

```
npm run dev         # development server
npm run build       # production build
npm run start       # serve the production build
npm run typecheck   # generate route types, then check TypeScript
npm run lint        # ESLint
npm test            # unit tests (Vitest), no backend needed
npm run test:watch  # the same, re-run on every change
npm run e2e         # browser tests (Playwright), see below
```

On Windows, run the unit tests with `npm test`, not with `npx vitest`. Started from a folder
whose drive letter is written small (`d:\...`, as some terminals do), Vitest loads itself
twice and every test fails with "failed to find the current suite". `npm test` goes through
`scripts/test.mjs`, which corrects the drive letter first.

## Browser tests

The browser tests drive a real browser against the real backend and database. Nothing is
mocked, with one exception: the answer "more than 10,000 lines" to a download of the audit
log, which would take ten thousand lines to get for real. Before running them, start the database, the backend and this app.

```
E2E_BASE_URL=http://localhost:3000 \
E2E_PLATFORM_ADMIN_EMAIL=<the administrator from the backend's .env> \
E2E_PLATFORM_ADMIN_PASSWORD=<their password> \
npm run e2e
```

- The first time, run `npx playwright install chromium`, or set `E2E_BROWSER_CHANNEL=chrome`
  (or `msedge`) to use a browser that is already installed.
- Every run creates its own institutions and people under a fresh code, through the API. They
  stay in the database afterwards, so point the tests at a database you can throw away.
- Screenshots of the main screens are saved to `test-results/screens/`.
- The tests cover signing in, the menu of each role, another institution being out of reach,
  notifications, invitations, a session that ends mid-work, light and dark, automatic
  accessibility checks, keyboard use, and a phone-sized screen. For the admin console they
  click through the whole chain: create an institution, invite its administrator, switch it
  on, the administrator adds departments and invites a member, the member joins; then roles,
  suspending, removing, two people editing the same record, paging, and closing an institution.
  For cases they follow one from the report to the end with five different people: reporting
  with equipment from the register, correcting, withdrawing, a colleague who may not see it,
  taking and handing over, a repair done on the spot, the manager's approval, closing with
  "what was done"; then a request that pauses and resumes, equipment that is sent away and
  comes back, the list's views and filters, and two people correcting the same case.
  For letters and transfers they enter a letter from a case, attach, open, download and
  withdraw a scan (including one just under the size limit and one over it), send an
  outgoing letter, ask for a transfer from the case, record leaving and arriving and watch
  the case follow, send the equipment back, and check that staff and another institution
  cannot reach any of it.
  For incidents and problems they follow an incident from the first report through a
  workaround, "put right", "it broke again" and closing, with its case and what the person
  who reported it sees; then a problem written down from "where trouble repeats", through
  its cause and corrective actions to closed, a known issue with its incidents and cases,
  and staff and another institution kept out of both.
  For procurement they follow one request with four people: written as a draft with two
  rows, changed, quotations added with a scanned copy, the dearer one recommended with its
  reason, handed in, approved by the department's manager, given its final approval by the
  administrator, ordered, received, two of three pieces entered in the asset register and
  found there, and closed; then a department without a manager, a final approval that is
  blocked and says why, rejecting, taking back, cancelling, starting from a case and from
  an asset, a manager's own request, the home numbers leading to their lists, and staff
  and another institution kept out.
  For reports they read an institution whose numbers are known: every report for the
  administrator, the two about the register for an Asset Manager, their own department
  without money for a Department Manager, and a plain refusal for a manager placed in no
  department; a period chosen by hand, one that cannot be and one that is too long; an
  empty period; narrowing that survives a reload; the CSV file with the numbers of the
  screen; and staff and another institution kept out.
  For the audit logs they read the same institution's log as its administrator: newest
  first, a line followed to its record, narrowed by area, person and period, everything
  done to one case, more lines than a page holds, the CSV file and the line that taking it
  leaves; an IT Officer, staff and another institution kept out. Then the platform's log:
  a sign-in, a wrong password, an address nobody has, what was done to an institution,
  and everybody but a Platform Administrator kept out.
- They wait patiently (up to 25 seconds for one thing to appear). Everything runs on one
  computer next to the browser, and when memory is short any part can freeze for a few seconds.

## How the code is laid out

```
src/app/                  the pages (addresses), kept thin
src/components/screens/   what each page shows
src/components/shell/     the frame: menu, top bar, institution switcher, account menu
src/components/cases/     the pieces of the case screens: report form, equipment chooser,
                          progress line, history, assigning, its letters and transfers
src/components/letters/   the letter form, "record that it was sent", a row, the letter finder
src/components/transfers/ the transfer form, the steps line, leaving, arriving, sending back
src/components/files/     the box of attached files and the viewer, used by both
src/components/incidents/ the incident form, "it works again", its cases, the notice for
                          everyone, "part of an incident" on a case
src/components/problems/  the problem form, the progress line, corrective actions, links to
                          incidents and cases, "problems behind this"
src/components/procurement/ the request form with its rows, quotations and their scans, the
                          decision box, items and the asset register, order and delivery,
                          the requests of a case
src/components/reports/   the bar chart, headline numbers, the table under a chart, and one
                          file per report
src/components/audit/     the two days a log is narrowed to
src/components/timeline.tsx  what happened so far, for incidents, problems and procurement
src/components/detail.tsx the pieces every record's page is made of
src/components/forms/     the side panel for forms, labelled fields, "someone else changed this"
src/components/lists/     search box, filter, pager, the "…" menu of a row
src/components/ui/        buttons, inputs, dialogs (shadcn/ui)
src/lib/api/              the one place that talks to the backend, and its error messages
src/lib/platform/         institutions: requests, rules, form checks
src/lib/members/          people: requests, what can be done to whom, form checks
src/lib/structure/        departments and locations: requests, form checks
src/lib/cases/            cases: requests, form checks, and the rules of what is shown to whom
src/lib/letters/          letters: requests, form checks, rules
src/lib/transfers/        transfers: requests, form checks, rules, the "where is it" sentence
src/lib/files/            attached files: requests, and what may be attached
src/lib/incidents/        incidents: requests, form checks, rules, the "how things stand" sentence
src/lib/problems/         problems and their actions: requests, form checks, rules
src/lib/procurement/      procurement: requests, form checks, who may do what where it
                          stands, what blocks a step, adding up, the "how things stand" sentence
src/lib/reports/          reports: requests, which reports a role gets, what a period is,
                          how a report's lines become the rows of a chart
src/lib/audit/            the two audit logs: requests, what a search sends, where a line's
                          record is found, how an action is coloured
src/lib/timeline.ts       how a timeline entry is said in a sentence
src/lib/messages/en.ts    every text a person can read
src/lib/navigation.ts     which menu entries a set of permissions gives
e2e/                      browser tests
```

A few things worth knowing before changing something:

- **All texts live in `src/lib/messages/en.ts`.** Components never contain wording. Adding
  Sinhala or Tamil means adding one file of the same shape.
- **Errors are explained from the backend's error `code`**, in `src/lib/api/error-messages.ts`.
  A code without its own sentence falls back to a general one and shows a reference number
  the person can pass on.
- **Addresses inside an institution start with `/i/<institution id>/`.** The Platform
  Administrator's console is under `/platform`.
- **An invitation link has the form `/invitation#token=<token>`.** What follows `#` is never
  sent to a server, so the token stays out of server logs. The app takes it out of the address
  bar at once.
- **When the session runs out, the screen is locked, not left.** The person types their
  password again and carries on where they were, with nothing lost.
- **The bell asks for news every minute only while the person is active.** A tab left open
  therefore does not keep the session alive for ever.
- **Next.js keeps pages you just left in the background** so going back is instant. Because of
  that, never give an element a fixed `id`; use React's `useId()`. Panels and dialogs close
  themselves when their page is left (`usePanel`, `useCloseOnLeave`).
- **Search, filters and the page number of a list live in the address bar** (`useListParams`),
  so Back undoes a filter and a filtered list can be bookmarked or sent to a colleague.
- **Forms open in a side panel (`FormSheet`)** that does not close on a click beside it and
  asks before throwing away what was typed. Anything that matters asks first (`ConfirmDialog`),
  and stays open to say why if it could not be done.
- **Panels and dialogs give the keyboard focus back** to whatever opened them
  (`useReturnFocus`). Use it on any new dialog that has no button of its own.
- **What a case page offers is decided in one file,** `src/lib/cases/rules.ts`: which steps
  come next for whom, which of them ask for words, how the progress line is drawn, and how a
  history entry is said in a sentence. It mirrors the backend's rules so that people are not
  offered what would be refused; the backend still decides. Change the two together.
- **Letters and transfers share their building blocks:** the files box (`FilesCard`), the
  history (`RecordHistory`), the finder (`RecordPicker`) and the cache keys take the kind of
  record as a setting. The next kind of record with files or a history should use them too.
- **What a letter or transfer page offers is decided in `src/lib/letters/rules.ts` and
  `src/lib/transfers/rules.ts`,** the same way as for cases. What can no longer be changed is
  shown with its reason, not hidden.
- **A file is fetched when the person opens it, never linked to directly,** so it passes the
  same sign-in and permission check as everything else.
- **A form that changes its words with the record's state decides them when it opens.** After
  saving, the record changes at once, and the panel must not change its title while it closes.
- **A select whose choices arrive later must be controlled** (`Controller`). Left to the
  browser, it jumps to the first choice when the list arrives.
- **What an incident or problem page offers is decided in `src/lib/incidents/rules.ts` and
  `src/lib/problems/rules.ts`:** which step is the button, which go under "More actions",
  and why "It is resolved" is switched off. Only steps the backend lists as possible are
  offered.
- **`/incidents` is two screens:** the list for IT staff, the service status for everyone
  else. The notice at home and in the report form (`DisruptionNotice`) never holds anything
  up: when it cannot be loaded it simply is not there.
- **What a procurement request offers is decided in `src/lib/procurement/rules.ts`**
  (`requestActions`), from the reader's permissions, who wrote it, the stage, and what the
  backend says can follow and whether it is this reader's turn (`canDecide`). What blocks
  handing in or the final approval is worked out there too, so the button can be switched
  off with the reason next to it.
- **Whatever asks a question must outlive the answer.** The decision box disappears once
  the person has decided, but the piece that asked stays on the page for anyone who may
  decide: otherwise it is gone before it can say "approved". The same goes for the forms of
  a request, which stay for whoever works on it at every stage.
- **The files box takes its limit from where it is used:** 20 files for a letter or a
  transfer, 5 for a quotation.
- **A report is counted by the backend; the app only draws it.** Which tabs a role gets,
  what a period stands for and how lines become bars is in `src/lib/reports/rules.ts`. A
  report's lines bring a name along, but where the app has its own word for a stage or a
  kind ("Request for help") that word is used, so a report reads like every other screen.
- **A chart never stands alone.** `ChartCard` (`src/components/reports/figures.tsx`) puts
  the same numbers in a table under it; to a screen reader the drawing is one picture with
  a name, and the table is where the numbers are read. Where the bars already say
  everything (three fixed bars), the table is there for screen readers only.
- **The chart colours are `--series-1` and `--series-2` in `src/app/globals.css`,** set for
  light and for dark. They were checked to stay apart for colour-blind readers on the
  card's background; check again before changing them. Text on a chart uses the text
  colours, never a bar's colour.
- **Each report has its own piece of the page** (`key={report}`): the numbers of one report
  must never be handed to the drawing of another while the next one is counted.
- **A button with a longer hidden name must still contain its visible words** ("Take off"
  → "Take off IT-2026-0001"), or voice control cannot find it. The accessibility check
  fails otherwise.
- **An invitation link is shown once** (`InvitationLinkDialog`): the backend sends no email and
  keeps only a fingerprint of the token, so the app cannot show it again either.

This project uses Next.js 16, which differs from older versions in several places. Its own
documentation is installed with it, under `node_modules/next/dist/docs/`.
