# CivicDesk frontend

The web application people use: a Next.js app that talks to the CivicDesk backend. It holds
no data and no rules of its own. Every permission is decided by the backend; the app only
avoids showing what a person may not do.

## What is here so far (Phases 9A to 9C)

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

People who may only look (an IT Officer at the people, everyone at the departments and
locations) get the same screens without the buttons. A member of staff sees a simpler case
page: they can comment, and correct or withdraw their own case until IT staff start on it.

Sections that are not built yet say "is on its way" instead of leading nowhere.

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
mocked. Before running them, start the database, the backend and this app.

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
- They wait patiently (up to 25 seconds for one thing to appear). Everything runs on one
  computer next to the browser, and when memory is short any part can freeze for a few seconds.

## How the code is laid out

```
src/app/                  the pages (addresses), kept thin
src/components/screens/   what each page shows
src/components/shell/     the frame: menu, top bar, institution switcher, account menu
src/components/cases/     the pieces of the case screens: report form, equipment chooser,
                          progress line, history, assigning
src/components/forms/     the side panel for forms, labelled fields, "someone else changed this"
src/components/lists/     search box, filter, pager, the "…" menu of a row
src/components/ui/        buttons, inputs, dialogs (shadcn/ui)
src/lib/api/              the one place that talks to the backend, and its error messages
src/lib/platform/         institutions: requests, rules, form checks
src/lib/members/          people: requests, what can be done to whom, form checks
src/lib/structure/        departments and locations: requests, form checks
src/lib/cases/            cases: requests, form checks, and the rules of what is shown to whom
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
- **An invitation link is shown once** (`InvitationLinkDialog`): the backend sends no email and
  keeps only a fingerprint of the token, so the app cannot show it again either.

This project uses Next.js 16, which differs from older versions in several places. Its own
documentation is installed with it, under `node_modules/next/dist/docs/`.
