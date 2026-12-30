package com.taskflow.job.job;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import com.taskflow.job.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DashboardService {
    private static final List<JobStatus> PENDING = List.of(JobStatus.PENDING, JobStatus.QUEUED, JobStatus.SCHEDULED);
    private final JobRepository jobs;
    public DashboardService(JobRepository jobs) { this.jobs = jobs; }

    @Transactional(readOnly = true)
    public Map<String, Object> summary(UUID owner, boolean admin) {
        var total = admin ? jobs.count() : jobs.countByOwnerId(owner);
        var successful = count(owner, admin, List.of(JobStatus.COMPLETED));
        var failed = count(owner, admin, List.of(JobStatus.FAILED));
        var running = count(owner, admin, List.of(JobStatus.RUNNING));
        var pending = count(owner, admin, PENDING);
        return Map.of("totalJobs", total, "successfulJobs", successful, "failedJobs", failed,
                "runningJobs", running, "pendingJobs", pending, "generatedAt", Instant.now().toString());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> trends(UUID owner, boolean admin, String range) {
        var now = Instant.now();
        var hourly = "24h".equals(range);
        int count = hourly ? 24 : "7d".equals(range) ? 7 : "30d".equals(range) ? 30 : 0;
        if (count == 0) throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TREND_RANGE", "Range must be 24h, 7d or 30d");
        var unit = hourly ? ChronoUnit.HOURS : ChronoUnit.DAYS;
        var start = now.truncatedTo(unit).minus(count - 1L, unit);
        var results = admin
                ? (hourly ? jobs.countHourlyTrendBuckets(start, List.of(JobStatus.COMPLETED, JobStatus.FAILED))
                        : jobs.countDailyTrendBuckets(start, List.of(JobStatus.COMPLETED, JobStatus.FAILED)))
                : (hourly ? jobs.countHourlyTrendBucketsByOwner(owner, start, List.of(JobStatus.COMPLETED, JobStatus.FAILED))
                        : jobs.countDailyTrendBucketsByOwner(owner, start, List.of(JobStatus.COMPLETED, JobStatus.FAILED)));
        var grouped = results.stream().collect(Collectors.toMap(
                bucket -> bucket.getBucket().truncatedTo(unit).toString() + ":" + bucket.getStatus(),
                TrendBucket::getTotal));
        var points = new ArrayList<Map<String, Object>>();
        for (int offset = 0; offset < count; offset++) {
            var timestamp = start.plus(offset, unit);
            points.add(Map.of("timestamp", timestamp.toString(),
                    "completed", grouped.getOrDefault(timestamp.toString() + ":" + JobStatus.COMPLETED, 0L),
                    "failed", grouped.getOrDefault(timestamp.toString() + ":" + JobStatus.FAILED, 0L)));
        }
        return Map.of("range", range, "interval", hourly ? "hour" : "day", "points", points);
    }

    @Transactional(readOnly = true)
    public List<JobResponse> recent(UUID owner, boolean admin, int limit) {
        if (limit < 1 || limit > 100) throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_LIMIT", "Limit must be between 1 and 100");
        var rows = admin ? jobs.findTop100ByStartedAtIsNotNullOrderByStartedAtDesc()
                : jobs.findTop100ByOwnerIdAndStartedAtIsNotNullOrderByStartedAtDesc(owner);
        return rows.stream().sorted(Comparator.comparing(JobEntity::getStartedAt).reversed()).limit(limit)
                .map(JobResponse::from).toList();
    }

    private long count(UUID owner, boolean admin, List<JobStatus> statuses) {
        return admin ? jobs.countByStatusIn(statuses) : jobs.countByOwnerIdAndStatusIn(owner, statuses);
    }
}
