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
- Timestamps are ISO-8601 in UTC (`2026-11-28T12:30:00Z`).
- A single resource is returned as-is, with no wrapper object.
- Creating a resource returns `201` with a `Location` header.
- Updates carry the `version` last read by the client. A stale version returns `409`.

## Pagination

- `page` (starting at 0), `size` (default 20, maximum 100) and `sort`.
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
| 500 | Unexpected server error | `internal.error` |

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

## Request tracing

Every response carries `X-Request-Id`. A client may send its own (letters, digits, `.`, `_`,
`-`, up to 64 characters); anything else is replaced with a generated value.
