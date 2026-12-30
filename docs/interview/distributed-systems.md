# Distributed systems study notes

The app starts as one deployable service but may run multiple instances. Database conditional updates and uniqueness constraints coordinate job and schedule claims across them. Local locks, active-worker gauges, cancellation maps, and SSE replay buffers are per process. A scale-out deployment therefore needs careful interpretation of those local mechanisms.

Leases recover work after a process disappears, but a lease can expire while a slow worker is still executing. Fencing tokens or lease renewal and idempotent side effects help prevent stale workers from corrupting state. The current design uses heartbeat/lease state and at-least-once retry; no exactly-once guarantee is claimed. SSE reconnect refetches current state instead of relying on durable event replay.

Interview prompts: What failure window creates duplicate side effects? Why is exactly-once execution hard? How do leases differ from locks? What changes when polling two replicas? How might a durable broker or shared event log change the design, and what new failure modes would it add?
