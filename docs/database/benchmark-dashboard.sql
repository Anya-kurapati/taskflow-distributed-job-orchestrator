-- Run with psql against a disposable database after applying Flyway V1-V3.
-- The transaction rolls back generated rows and the candidate index on success.
-- Never use this fixture against a shared or production database.
BEGIN;

CREATE TEMP TABLE taskflow_benchmark_owners (slot INTEGER PRIMARY KEY, id UUID NOT NULL) ON COMMIT DROP;
INSERT INTO taskflow_benchmark_owners (slot, id)
SELECT generated.slot, gen_random_uuid() FROM generate_series(1, 100) AS generated(slot);

INSERT INTO users (id, display_name, email, password_hash, role, enabled, version, created_at, updated_at)
SELECT id, 'Benchmark owner', 'taskflow-benchmark-' || id || '@example.invalid', 'not-a-login-hash',
       'OPERATOR', TRUE, 0, now(), now()
FROM taskflow_benchmark_owners;

INSERT INTO jobs (id, owner_id, name, job_type, target, status, priority, timeout_seconds,
                  max_retries, retry_delay_seconds, attempts, completed_at, version, created_at, updated_at)
SELECT gen_random_uuid(), owner.id, 'Benchmark job ' || sample.n, 'report.generate', '{}'::jsonb,
       CASE WHEN sample.n % 10 = 0 THEN 'FAILED'
            WHEN sample.n % 10 = 9 THEN 'QUEUED'
            ELSE 'COMPLETED' END,
       'LOW', 60, 0, 0, 1,
       CASE WHEN sample.n % 10 = 9 THEN NULL
            ELSE now() - ((sample.n % 43200) || ' minutes')::interval END,
       0, now(), now()
FROM generate_series(1, 100000) AS sample(n)
JOIN taskflow_benchmark_owners owner ON owner.slot = ((sample.n - 1) % 100) + 1;

ANALYZE jobs;

SELECT id AS benchmark_owner_id FROM taskflow_benchmark_owners WHERE slot = 1 \gset

-- Baseline plans with the existing migration indexes. These cover the
-- owner-scoped and global admin query shapes at each supported range.
EXPLAIN (ANALYZE, BUFFERS, SETTINGS)
SELECT date_trunc('hour', completed_at), status, count(*)
FROM jobs
WHERE owner_id = :'benchmark_owner_id'
  AND completed_at >= now() - interval '24 hours'
  AND status IN ('COMPLETED', 'FAILED')
GROUP BY 1, 2;
EXPLAIN (ANALYZE, BUFFERS, SETTINGS)
SELECT date_trunc('day', completed_at), status, count(*)
FROM jobs
WHERE owner_id = :'benchmark_owner_id'
  AND completed_at >= now() - interval '7 days'
  AND status IN ('COMPLETED', 'FAILED')
GROUP BY 1, 2;
EXPLAIN (ANALYZE, BUFFERS, SETTINGS)
SELECT date_trunc('day', completed_at), status, count(*)
FROM jobs
WHERE owner_id = :'benchmark_owner_id'
  AND completed_at >= now() - interval '30 days'
  AND status IN ('COMPLETED', 'FAILED')
GROUP BY 1, 2;
EXPLAIN (ANALYZE, BUFFERS, SETTINGS)
SELECT date_trunc('hour', completed_at), status, count(*)
FROM jobs
WHERE completed_at >= now() - interval '24 hours'
  AND status IN ('COMPLETED', 'FAILED')
GROUP BY 1, 2;
EXPLAIN (ANALYZE, BUFFERS, SETTINGS)
SELECT date_trunc('day', completed_at), status, count(*)
FROM jobs
WHERE completed_at >= now() - interval '7 days'
  AND status IN ('COMPLETED', 'FAILED')
GROUP BY 1, 2;
EXPLAIN (ANALYZE, BUFFERS, SETTINGS)
SELECT date_trunc('day', completed_at), status, count(*)
FROM jobs
WHERE completed_at >= now() - interval '30 days'
  AND status IN ('COMPLETED', 'FAILED')
GROUP BY 1, 2;

-- Run the same plan before and after this candidate index. Record insert cost,
-- index size, execution time, and shared buffers before deciding to migrate it.
CREATE INDEX taskflow_benchmark_owner_terminal_time ON jobs(owner_id, completed_at, status);
ANALYZE jobs;
EXPLAIN (ANALYZE, BUFFERS, SETTINGS)
SELECT date_trunc('hour', completed_at), status, count(*)
FROM jobs
WHERE owner_id = :'benchmark_owner_id'
  AND completed_at >= now() - interval '24 hours'
  AND status IN ('COMPLETED', 'FAILED')
GROUP BY 1, 2;
EXPLAIN (ANALYZE, BUFFERS, SETTINGS)
SELECT date_trunc('day', completed_at), status, count(*)
FROM jobs
WHERE owner_id = :'benchmark_owner_id'
  AND completed_at >= now() - interval '7 days'
  AND status IN ('COMPLETED', 'FAILED')
GROUP BY 1, 2;
EXPLAIN (ANALYZE, BUFFERS, SETTINGS)
SELECT date_trunc('day', completed_at), status, count(*)
FROM jobs
WHERE owner_id = :'benchmark_owner_id'
  AND completed_at >= now() - interval '30 days'
  AND status IN ('COMPLETED', 'FAILED')
GROUP BY 1, 2;
EXPLAIN (ANALYZE, BUFFERS, SETTINGS)
SELECT date_trunc('hour', completed_at), status, count(*)
FROM jobs
WHERE completed_at >= now() - interval '24 hours'
  AND status IN ('COMPLETED', 'FAILED')
GROUP BY 1, 2;
EXPLAIN (ANALYZE, BUFFERS, SETTINGS)
SELECT date_trunc('day', completed_at), status, count(*)
FROM jobs
WHERE completed_at >= now() - interval '7 days'
  AND status IN ('COMPLETED', 'FAILED')
GROUP BY 1, 2;
EXPLAIN (ANALYZE, BUFFERS, SETTINGS)
SELECT date_trunc('day', completed_at), status, count(*)
FROM jobs
WHERE completed_at >= now() - interval '30 days'
  AND status IN ('COMPLETED', 'FAILED')
GROUP BY 1, 2;
SELECT pg_size_pretty(pg_relation_size('taskflow_benchmark_owner_terminal_time')) AS candidate_index_size;

ROLLBACK;
