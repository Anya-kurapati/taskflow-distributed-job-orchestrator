package com.taskflow.job.job;

import java.time.Instant;
import java.util.Map;

public record JobResponse(
        String id,
        String name,
        String description,
        String type,
        String status,
        String priority,
        Map<String, Object> target,
        int timeoutSeconds,
        int maxRetries,
        int retryDelaySeconds,
        int attempts,
        Instant createdAt,
        Instant updatedAt,
        Instant scheduledAt,
        Instant nextRunAt,
        Instant startedAt,
        Instant completedAt,
        Map<String, Object> lastError,
        String scheduleId) {

    public static JobResponse from(JobEntity job) {
        return new JobResponse(job.getId().toString(), job.getName(), job.getDescription(), job.getType(),
                job.getStatus().name(), job.getPriority().name(), job.getTarget(), job.getTimeoutSeconds(),
                job.getMaxRetries(), job.getRetryDelaySeconds(), job.getAttempts(), job.getCreatedAt(),
                job.getUpdatedAt(), job.getScheduledAt(), job.getNextRunAt(), job.getStartedAt(),
                job.getCompletedAt(), job.getLastError(), job.getScheduleId() == null ? null : job.getScheduleId().toString());
    }
}
