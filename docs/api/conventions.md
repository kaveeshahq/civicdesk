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

- Sign-in is HTTP Basic with email and password, checked on every request. This is a Phase 2
  stopgap for Platform Administrators calling the API directly; Phase 3 replaces it with a
  session cookie and CSRF protection. A `401` never carries a `WWW-Authenticate` header, so
  browsers do not show their own password prompt.
- Default-deny: an endpoint is unreachable until it is explicitly opened in `SecurityConfig`.
- Authorization is checked on the server for every request. Hiding something in a client is
  not access control.
- A request for another institution's resource is answered `404`, not `403`, so that the
  existence of the resource is not revealed.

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
