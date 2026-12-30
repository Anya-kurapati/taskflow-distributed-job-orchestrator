# Indexing strategy

Indexes are defined in the Flyway migrations beside the tables they support. The current indexes cover owner-scoped job listing, owner/status filtering, due-job dispatch, schedule polling, execution claiming, lease recovery, execution history, and audit history. See `V2__identity_and_job_domains.sql` for the authoritative definitions.

## Read paths and trade-offs

| Read path | Current index | Trade-off |
|---|---|---|
| Jobs for one owner ordered by creation time | `(owner_id, created_at DESC)` | Speeds listing; adds write and storage cost. |
| Owner status filtering and listing | `(owner_id, status, created_at DESC)` | Supports common combined filters; overlapping indexes should be evaluated with real plans. |
| Worker due queue | `(status, next_run_at)` | Supports status plus due-time scans; queue contention still needs PostgreSQL multi-process testing. |
| Schedule history | `(owner_id, created_at DESC)` | Keeps owner views index-backed. |
| Execution claim/recovery | `(status, scheduled_for, created_at)` and `(status, lease_expires_at)` | Makes candidate lookup practical; conditional updates remain the correctness boundary. |
| Attempt/audit history | Foreign-key plus descending time indexes | Keeps detail views bounded and ordered. |

Dashboard trend queries now aggregate by time bucket and status in the database. No new dashboard index is added yet: an index should follow `EXPLAIN (ANALYZE, BUFFERS)` evidence on PostgreSQL with representative cardinality, not guesswork. The likely owner query candidate is `(owner_id, completed_at, status)`; compare it with `(owner_id, status, completed_at)` and the existing indexes before deciding. A separate admin query index has a different selectivity profile and should only be added if measured use justifies its write cost.

## Measurement procedure

Use a disposable PostgreSQL 17 database with anonymized/generated rows. Capture plans for the exact owner and admin trend SQL, owner/status job listing, execution claiming, and expired lease recovery. Record row counts, table/index sizes, `EXPLAIN (ANALYZE, BUFFERS, WAL, SETTINGS)`, and migration state before and after each candidate index. Repeat after `ANALYZE`, compare warm and cold cache runs, and retain the raw output. Never drop or create indexes in a shared or production database as part of an experiment.

No PostgreSQL plan comparison or measured index win has been recorded yet.
