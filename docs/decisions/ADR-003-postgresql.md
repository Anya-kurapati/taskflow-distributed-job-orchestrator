# ADR-003: Use PostgreSQL as the system of record

- Status: Accepted
- Context: Persistent ownership, execution history, schedule occurrence uniqueness, leases, conditional claims, and JSON job payloads need one durable transactional store.
- Decision: Use PostgreSQL 17 with Flyway-managed SQL, relational columns for query-critical fields, and JSONB for flexible payloads/results.
- Consequences: Constraints, transactions, indexes, and compare-and-set updates provide correctness across application instances. H2 compatibility tests are fast but cannot prove PostgreSQL locking, planner, or JSONB behavior. PostgreSQL-specific integration and query-plan runs are release gates before claiming those properties.
- Verification: `V1`–`V3` Flyway migrations and database documentation. The local environment has no PostgreSQL server, so live PostgreSQL verification remains pending.
