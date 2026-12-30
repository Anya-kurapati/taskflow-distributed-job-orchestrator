# Java concurrency study notes

## Why the worker combines primitives

`ThreadPoolExecutor` bounds active threads and queued tasks; `Semaphore` limits concurrent outbound webhooks; `AtomicInteger` tracks local active work; `ConcurrentHashMap` tracks cancellable local futures; `CompletableFuture`/`FutureTask` coordinate results and timeouts. Dispatch accounts for both free worker threads and remaining queue slots. The timeout begins when the task starts running, not when it is accepted into the queue. Each primitive solves a process-local concern. None of them prevents two JVMs claiming the same database row.

Graceful shutdown closes dispatch admission first, then lets accepted work finish for up to the configured grace period. A lifecycle test holds one task while another waits in the queue, begins shutdown, releases the active task, and verifies both finish before shutdown returns. If the grace period expires, remaining local work is interrupted; this is best-effort and cannot roll back an external side effect.

## Correctness and failure

The database conditional claim and lease are the cross-process invariant. A worker crash after an external side effect but before commit can cause retry and a duplicate side effect. The system therefore offers at-least-once behavior; idempotency keys or idempotent handlers are needed for safe effects. Queue saturation rejects work for later polling rather than growing memory without bound.

## Trade-offs and alternatives

An unbounded cached pool risks resource exhaustion; a fixed pool with bounded queue makes capacity explicit but can delay work. A broker could decouple dispatch and worker scaling, but adds another durable system and operational burden. This project keeps PostgreSQL as the queue until measurements justify that change.

## Interview prompts

- What does `AtomicInteger` make atomic, and what invariants still need a lock or transaction?
- Why does a `ConcurrentHashMap` not coordinate two application replicas?
- How do interruption, timeout, and cancellation differ for an HTTP request already sent?
- What happens to retry safety if a worker crashes after doing the side effect?
- How would you load-test pool saturation and tune queue capacity?

The notes support learning; they do not establish that the user has demonstrated interview readiness.
