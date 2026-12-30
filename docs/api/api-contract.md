# API contract status

The frontend calls the same `/api/v1` routes implemented by the backend. JSON responses are checked at the frontend boundary with Zod. Pagination is one-based (`page=1` is the first page).

## Authentication

- `GET /auth/csrf`
- `POST /auth/register`, `POST /auth/login`, `POST /auth/refresh`, `POST /auth/logout`
- `GET /auth/me`

Login/register/refresh return a short-lived RS256 access token and set HttpOnly access and rotating refresh cookies. The browser client keeps the bearer token in memory; the access cookie permits native `EventSource` requests. Refresh credentials are hashed in storage and rotation reuse revokes the token family. Unsafe requests require the double-submit `XSRF-TOKEN` cookie and `X-XSRF-TOKEN` header.

## Jobs and dashboard

- `GET/POST /jobs`, `GET /jobs/{id}`, `GET /jobs/{id}/executions`
- `POST /jobs/{id}/{retry|pause|resume|cancel}`
- `GET /task-types`
- `GET /dashboard/summary`, `GET /dashboard/trends?range=24h|7d|30d`, `GET /dashboard/recent-executions?limit=N`

Job list filtering supports `search`, `status`, `type`, `sort=createdAt:asc|desc`, `page`, and `pageSize`. Reads are owner-scoped; admins may read across owners. Retry attempts are stored separately. Registered internal task catalog entries execute as explicitly labelled local dry runs; the HTTP adapter makes bounded requests with redirects disabled, destination revalidation, and no credential headers.

## Schedules

- `GET/POST /schedules`, `GET/PUT/DELETE /schedules/{id}`
- `POST /schedules/{id}/{pause|resume}`
- `GET /schedules/upcoming?limit=N`

Triggers are `ONCE` (`runAt`) or `CRON` (`expression`, IANA `timezone`). Five-field cron expressions are accepted and seconds default to zero; Spring's cron parser evaluates next occurrences in the schedule timezone. Misfires coalesce: the due occurrence is emitted once and the next cron time advances from the poll time. `SKIP` suppresses an occurrence when the schedule already has a running execution; `ALLOW` creates it.

## Live updates

`GET /events` streams user-scoped SSE messages using the same event JSON shapes consumed by the frontend. IDs support a small in-memory replay buffer on the current application instance; clients invalidate/refetch their queries after reconnect. Event history is not durable or shared between multiple application instances.

## Errors

Errors use Spring `ProblemDetail` with TaskFlow fields such as `code`, `timestamp`, `path`, `correlationId`, and validation `errors`. The correlation ID matches `X-Request-Id`. Unexpected failures return a generic detail and do not expose exception messages.

```json
{
  "type": "https://taskflow.local/problems/validation-error",
  "title": "Bad Request",
  "status": 400,
  "detail": "Request validation failed",
  "code": "VALIDATION_ERROR",
  "timestamp": "2026-12-06T00:00:00Z",
  "path": "/api/v1/example",
  "correlationId": "server-generated-uuid",
  "errors": [{ "field": "name", "message": "must not be blank" }]
}
```

The H2-backed integration suite covers the API routes, worker claims, and schedule generation. PostgreSQL-specific locking/query plans, production deployment, and a real end-to-end browser session remain unverified.
