package com.taskflow.job.job;

import java.time.Instant;
import java.util.Map;

public record ScheduleResponse(String id, String name, String description, String status,
        Map<String, Object> trigger, String overlapPolicy, Map<String, Object> jobTemplate,
        Instant nextRunAt, Instant lastRunAt, String lastJobId, String lastRunOutcome,
        Instant createdAt, Instant updatedAt) {
    public static ScheduleResponse from(JobScheduleEntity schedule) {
        var trigger = schedule.getScheduleType().equals("ONCE")
                ? Map.<String, Object>of("type", "ONCE", "runAt", schedule.getRunAt())
                : Map.<String, Object>of("type", "CRON", "expression", schedule.getCronExpression(), "timezone", schedule.getTimezone());
        return new ScheduleResponse(schedule.getId().toString(), schedule.getName(), schedule.getDescription(),
                schedule.getStatus(), trigger, schedule.getOverlapPolicy(), schedule.getJobTemplate(),
                schedule.getNextRunAt(), schedule.getLastRunAt(),
                schedule.getLastJobId() == null ? null : schedule.getLastJobId().toString(),
                schedule.getLastRunOutcome(), schedule.getCreatedAt(), schedule.getUpdatedAt());
    }
}
