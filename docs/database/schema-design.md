# Database schema design

## Model

`V2__identity_and_job_domains.sql` adds the identity, schedule, job, execution, attempt, and audit schema while leaving V1 immutable. `V3__schedule_run_metadata.sql` adds schedule last-job and outcome fields.

- `users` stores normalized email, BCrypt hash, role, enabled state, and an optimistic version.
- `refresh_tokens` stores only a SHA-256 hash of each opaque token. Rows share a `token_family_id`, and a replacement pointer records rotation.
- `job_schedules` stores persistent one-time or cron triggers, timezone, next/last fire time, overlap policy, and the job template as JSONB.
- `jobs` stores an owned job definition, registered task/webhook target, retry/timeout limits, and the last display state expected by the existing UI.
- `job_executions` stores each requested run occurrence, stable idempotency key, state, worker lease, heartbeat, result, and error.
- `job_execution_attempts` stores each attempt independently, so retries do not overwrite prior outcomes.
- `audit_events` stores actor, target entity, action, metadata, and event time.

The schedule occurrence unique key is `(schedule_id, scheduled_for)`. Manual execution idempotency uses the separate non-null `idempotency_key`, allowing manual runs to coexist with schedule-generated occurrences. The definition table and occurrence tables remain distinct; `jobs.status` is a compatibility/display projection while execution truth belongs in `job_executions`.

## Constraints and indexes

Check constraints validate status/role/priority vocabularies, retry limits, timeout bounds, and trigger shape. Foreign keys preserve ownership references and cleanup behaviour. Indexes cover owner-scoped job listing, status filtering, due schedules, worker claim lookups, expired leases, execution history, and audit history. JSONB is reserved for variable job targets, templates, results, errors, and audit metadata; identifiers, state, timestamps, and query keys remain relational columns.

V1–V3 and Hibernate schema validation pass against H2 2.5 in PostgreSQL compatibility mode. PostgreSQL 17 execution is still pending because Docker is unavailable in this environment. Query plan measurements, partial indexes, lock behaviour, and transaction isolation comparisons are not claimed as completed.
