# Query optimisation and benchmark plan

## Current change

`DashboardService.trends` used to load every terminal job after the requested time and group those entities in Java. It now asks `JobRepository` to group by `date_trunc` time bucket and status, returning only the non-empty aggregates. The API fills missing buckets in memory (at most 30 daily or 24 hourly points). The owner query applies the owner predicate before grouping; the admin query is intentionally global.

This reduces entity hydration, network transfer, and heap use as history grows. It does not establish a measured latency improvement. The Hikari connection initialization explicitly sets each database session to UTC so PostgreSQL `date_trunc` buckets match `Instant.truncatedTo` in the response. Verify `SHOW TIME ZONE` after connecting to each runtime database profile.

## Correctness checks

The backend integration suite asserts an authenticated owner receives the expected completed and failed counts for the same hour. H2 PostgreSQL compatibility mode provides a fast query-shape check; only PostgreSQL 17 can establish production dialect, timezone, planner, and locking behavior.

## PostgreSQL measurement checklist

1. Start an isolated PostgreSQL 17 instance and apply Flyway migrations.
2. Generate at least 100,000 jobs across many owners, with realistic status and completion-time skew; run `ANALYZE jobs`.
3. Run the owner and admin trend queries over 24-hour, 7-day, and 30-day ranges with `EXPLAIN (ANALYZE, BUFFERS, SETTINGS)`.
4. Capture the listing, execution-claim, and expired-lease plans as controls.
5. Compare the existing index set against one candidate index at a time. Record execution time, shared buffer hits/reads, rows scanned/returned, index size, and insert/update cost.
6. Repeat each run several times, report median and range, and retain the SQL, PostgreSQL version, settings, and raw plans.
7. Keep only indexes that materially improve a required read path without unacceptable write/storage cost; encode accepted changes in a new Flyway migration.

The local environment checked for this work has no running Docker daemon and no PostgreSQL listener on port 5432, so these measurements remain pending. `benchmark-dashboard.sql` is a psql fixture for a disposable database: it creates 100,000 jobs across 100 owners, captures owner-scoped and global/admin trend plans for 24-hour, 7-day, and 30-day windows, adds one candidate index, repeats the same six query shapes, records index size, and rolls all changes back. Compare the plans across repeated runs and record medians/ranges; this fixture is a reproducible workload, not evidence of a speedup. Index build and write overhead need separate measurement before deciding whether to keep the candidate. Do not present estimates as measurements.
