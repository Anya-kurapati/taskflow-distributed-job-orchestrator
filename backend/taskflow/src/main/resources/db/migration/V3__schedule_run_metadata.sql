ALTER TABLE job_schedules
    ADD COLUMN last_job_id UUID REFERENCES jobs(id) ON DELETE SET NULL;

ALTER TABLE job_schedules
    ADD COLUMN last_run_outcome VARCHAR(10) CHECK (last_run_outcome IN ('CREATED', 'SKIPPED'));
