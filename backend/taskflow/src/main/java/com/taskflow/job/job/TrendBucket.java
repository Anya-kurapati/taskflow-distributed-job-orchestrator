package com.taskflow.job.job;

import java.time.Instant;

/** Database-aggregated completed/failed job counts for one UTC time bucket. */
public interface TrendBucket {
    Instant getBucket();
    JobStatus getStatus();
    long getTotal();
}
