# Execution engine

## Claim and dispatch

The worker poller asks the database to conditionally claim due execution rows, creating the persisted attempt and lease in a transaction. The conditional state transition is the coordination boundary across JVMs; a local `ReentrantLock` only prevents overlapping poll loops inside one process. It dispatches only as many claims as the remaining worker slots plus queue capacity can accept. The bounded `ThreadPoolExecutor` queue provides backpressure without unbounded memory growth. A task's execution timeout starts when a worker begins it, so queue wait is not counted as execution time; lease heartbeats cover both running and locally queued claims. Shutdown closes admission and acquires the dispatch lock before shutting down the executor, so an in-progress claim loop can submit or roll back before the pool stops accepting work.

## Run and persist

The worker uses `CompletableFuture`/`FutureTask` to coordinate completion and timeout, `Semaphore` to cap concurrent webhook calls, `AtomicInteger` for active-work metrics, and a `ConcurrentHashMap` to track local in-flight futures for cancellation. Each attempt is stored independently. Results and errors update execution state transactionally and publish an after-commit owner event.

## Failure model

Transient failures retry with capped exponential backoff plus jitter. Persisted lease and heartbeat timestamps allow expired work to be recovered after process loss; retry limits eventually dead-letter work. Shutdown stops polling, allows a grace period, then interrupts remaining local tasks. Cancellation is best effort once external HTTP work has begun. A process can crash after a side effect but before persisting success, so delivery is at-least-once; handlers need idempotency keys or idempotent operations.

The suite covers duplicate claim competition, successful result persistence, retry/dead-letter, expired-lease recovery, bounded queue saturation, the distinction between queue wait and execution timeout, persisted execution timeout with cooperative handler interruption, graceful shutdown draining one active and one queued task, and a webhook concurrency cap lower than the worker pool size. Multi-JVM PostgreSQL locking and kill/restart tests remain. H2 tests do not prove PostgreSQL locking semantics.
