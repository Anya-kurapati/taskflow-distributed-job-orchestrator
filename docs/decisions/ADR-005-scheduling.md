# ADR-005: Persist schedule cursors and claim occurrences in PostgreSQL

- Status: Accepted
- Context: Schedules must survive restart and multiple scheduler loops must not enqueue the same occurrence.
- Decision: Store schedule type, timezone, next fire time, overlap policy, and job template in PostgreSQL. Advance a due schedule with a compare-and-set operation and give each `(schedule_id, scheduled_for)` occurrence a unique key. Compute cron times with Spring's cron parser.
- Consequences: Scheduler polling is restartable and database-backed. Current misfire policy coalesces missed times into one occurrence rather than backfilling. `SKIP` applies when a prior execution is already running; queued work is not treated as an overlap. Timezone database/session settings must be checked in PostgreSQL.
- Verification: H2 integration tests cover timezone-aware cron calculation and duplicate one-time occurrence prevention. Multi-process PostgreSQL poller tests remain needed.
