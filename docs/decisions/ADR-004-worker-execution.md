# ADR-004: Claim persisted work and execute on a bounded local pool

- Status: Accepted
- Context: Jobs must run asynchronously and concurrently while protecting the process from unbounded queue growth and coordinating duplicate claims across application instances.
- Decision: Persist execution/attempt state first; claim with a conditional database transition and lease; then submit to a bounded `ThreadPoolExecutor`. Apply per-webhook semaphores, timeouts, persisted retries, and lease recovery.
- Consequences: PostgreSQL is the cross-process coordination mechanism; in-memory locks only serialize one JVM. Work is at-least-once across crashes, so external handlers require idempotency. Bounded rejection provides backpressure but requires operational queue metrics and tests.
- Verification: `ExecutionStore`, `ExecutionWorkerPool`, and `ExecutionWorkerPoolIntegrationTests`. PostgreSQL multi-process tests and failure/overload simulations remain outstanding.
