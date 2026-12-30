# Backend architecture

TaskFlow is a Spring Boot modular monolith in `backend/taskflow`. The `security`, `user`, `job`, and `common` packages separate responsibilities while keeping one deployable service and one relational transaction boundary.

## Job execution

`JobEntity` is the editable definition and `JobExecutionEntity` is one requested occurrence. A bounded `ThreadPoolExecutor` uses a bounded `ArrayBlockingQueue` and abort rejection policy. A scheduled poller reads due occurrence IDs and claims each with a conditional database update that only succeeds while the occurrence is eligible and its parent job can run. This database condition coordinates separate JVMs; the process-local `ReentrantLock` only avoids overlapping poll loops in one JVM.

Each claim creates a durable attempt, increments counters, and grants a lease. Workers heartbeat leases, enforce task timeout by interrupting the submitted future, persist result/error state, and retry with capped exponential delay plus jitter. Expired leases are eligible for recovery. Processing is at least once: a worker can complete an external side effect and crash before recording success. A stable occurrence idempotency key is persisted, but downstream services must honor an idempotency key to prevent duplicate effects.

The pool uses `AtomicInteger` for process-local active-worker metrics, `ConcurrentHashMap` for in-flight handles, and a `Semaphore` to limit simultaneous HTTP webhooks. These are not distributed locks. Internal catalog task handlers are safe dry runs; external mail/report/storage adapters are not configured. The HTTP handler resolves and rejects non-global/private targets at execution, then uses OkHttp's per-request DNS resolver to connect only to those validated addresses. The URL hostname remains unchanged for the HTTP Host header, TLS SNI, and certificate checks. Redirects are disabled, response capture is bounded, credentials are rejected, and request timeouts are enforced.

## Persistent schedules

Schedules remain separate from jobs. A database poller reads due schedules, then compare-and-set advances `next_run_at` from the exact occurrence it read. Concurrent pollers cannot both claim that occurrence. A unique `(schedule_id, scheduled_for)` index protects generated execution identity. Cron polling coalesces missed occurrences after downtime; it does not backfill every missed interval. `SKIP` and `ALLOW` govern overlap with a running execution.

## Authentication and API

RSA JWT access tokens are short-lived; refresh secrets are opaque, hashed, rotated and family-revoked on reuse. Access and refresh cookies are HttpOnly and SameSite Strict. CSRF uses a double-submit token. All job/schedule reads are owner-filtered except for the ADMIN role. API errors use Problem Details with request IDs.

## Live updates and limits

The SSE endpoint is authenticated and filters by owner. After-commit domain events flow through an in-memory per-process hub with a small reconnect buffer. The frontend refetches cached data after reconnect. Events are not durable or cross-instance; durable replay would require a database event log or shared broker.

Actuator exposes health, info and authenticated metrics. Worker gauges cover active workers, queue depth, in-flight executions and available webhook permits; counters separate successful and failed attempts. Request IDs are added to the logging MDC for request-scoped correlation. These are process metrics/logs, not distributed tracing.

H2 PostgreSQL compatibility mode is used for automated tests. PostgreSQL 17, real multi-process contention, container startup, load measurements, AWS deployment, and measured query plans still require verification in an environment with Docker/AWS access and approved spending.
