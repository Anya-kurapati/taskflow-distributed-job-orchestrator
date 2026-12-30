# Engineering notes for review

Use this as a practice guide. Read the code and explain each item without relying on the notes before calling it interview-ready.

## Worker state and concurrency

- An execution row represents one occurrence; an attempt row represents one try. A job row is the user-facing definition and status projection.
- A JVM-local lock cannot coordinate two app instances. The conditional `UPDATE` claim makes one transition from eligible to `RUNNING`; only one instance receives an update count of one.
- The local pool has a fixed number of workers and a bounded queue. This bounds memory and latency under overload. The abort policy rejects work instead of growing a queue without limit.
- `AtomicInteger` and `ConcurrentHashMap` protect local metrics/handles only. Database state and leases are what coordinate instances.
- `Semaphore` places a lower cap on HTTP webhook concurrency than the general worker pool.
- The scheduled timeout interrupts the `FutureTask`; task handlers should respond to interruption. A handler doing non-interruptible I/O may still outlive the timeout until the HTTP request timeout or lease recovery.
- A lease lets another instance recover a worker that disappeared. Heartbeats renew the lease while work is active. This is at-least-once execution: a side effect can happen before a crash but before the success write. Downstream idempotency is required for effectively-once outcomes.

## Retries and scheduling

- Retry delay is `min(cap, base * 2^(attempt-1)) + jitter`, with retries bounded by the job definition.
- Schedule pollers compare-and-set the stored `next_run_at` they observed. A unique `(schedule_id, scheduled_for)` key also protects occurrence identity.
- Misfires coalesce: after downtime, the due occurrence is processed once and cron advances after the poll time. There is no backfill of every missed time.
- `SKIP` checks whether an occurrence from that schedule is already running; `ALLOW` accepts overlap.
- Cron evaluation uses the configured IANA timezone. Spring's parser is used to avoid another dependency; five-field expressions receive a zero-seconds field.

## Webhooks and events

- The webhook worker checks the URL at creation and again before execution, blocks private/reserved address ranges, pins the validated DNS answers in its per-request OkHttp resolver, disables redirects, caps captured response bytes, and applies a request timeout. A deterministic test simulates a DNS answer that would change on a second lookup and verifies the execution validator resolves only once; a local HTTP test verifies the original Host header is preserved while the socket connects to the pinned address.
- SSE requires authentication and publishes only to the JWT subject's emitter set. A bounded local replay buffer supports reconnects on that instance. Events are lost across restarts/instances, so the client refetches all queries after reconnection.
- Internal catalog tasks run in `DRY_RUN` mode. The portfolio does not claim to send email or perform external billing/report/storage operations.

## Measurements not yet claimed

H2 tests verify schema mapping and API/service behavior, but do not prove PostgreSQL locking equivalence. There is no 100,000-row `EXPLAIN ANALYZE` artifact, no measured before/after index comparison, and no AWS deployment/cost outcome. Those need Docker/PostgreSQL, representative data, and approved AWS access respectively.
