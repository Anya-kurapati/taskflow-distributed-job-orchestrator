# System design study notes

TaskFlow's current design favors a modular monolith and PostgreSQL-backed execution state. The user request enters the API, ownership and input validation run, and an execution occurrence is persisted. Workers claim rows through conditional updates, execute within bounded local capacity, and persist each attempt/result. A schedule poller advances persistent cursors and uses a unique occurrence key. SSE is a low-latency hint; clients refetch authoritative API state after reconnect.

The main trade-offs are: PostgreSQL simplicity versus broker throughput; at-least-once retry versus duplicate side-effect risk; bounded local capacity versus dispatch latency; and per-process SSE versus operational simplicity. The current app is not highly available as a whole, has no durable event replay, and has not been load-tested against PostgreSQL. Those limits belong in any system-design explanation.

Interview prompts: Define the job state machine and legal transitions. How would you prevent duplicate occurrence creation? How do you handle poison jobs? What metrics expose overload? How would you evolve to multiple worker fleets without changing API ownership semantics? Which measurements would justify RDS, SQS, or a shared event stream?
