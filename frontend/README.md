# CivicDesk frontend

The web application people use: a Next.js app that talks to the CivicDesk backend. It holds
no data and no rules of its own. Every permission is decided by the backend; the app only
avoids showing what a person may not do.

## What is here so far (Phase 9A)

- Signing in and out
- Accepting an invitation (choosing a password, or joining with an account you already have)
- Choosing the institution to work in, and switching between institutions
- The frame of the app: a menu that shows only what your role allows, on desktop and on a phone
- The notification bell and the notification inbox
- The Platform Administrator's console (its frame; the screens come in 9B)
- Light and dark appearance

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
npm run e2e         # browser tests (Playwright), see below
```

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
  notifications, invitations, the platform console, a session that ends mid-work, light and
  dark, automatic accessibility checks, keyboard use, and a phone-sized screen.

## How the code is laid out

```
src/app/                  the pages (addresses), kept thin
src/components/screens/   what each page shows
src/components/shell/     the frame: menu, top bar, institution switcher, account menu
src/components/ui/        buttons, inputs, dialogs (shadcn/ui)
src/lib/api/              the one place that talks to the backend, and its error messages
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
  that, never give an element a fixed `id`; use React's `useId()`.

This project uses Next.js 16, which differs from older versions in several places. Its own
documentation is installed with it, under `node_modules/next/dist/docs/`.
