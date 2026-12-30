package com.taskflow.job.job;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.taskflow.job.common.ApiException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ScheduleService {
    private final JobScheduleRepository schedules;
    private final JobExecutionRepository executions;
    private final JobRepository jobs;
    private final JobTargetValidator targetValidator;
    private final LiveEventPublisher liveEvents;

    public ScheduleService(JobScheduleRepository schedules, JobExecutionRepository executions, JobRepository jobs,
            JobTargetValidator targetValidator, LiveEventPublisher liveEvents) {
        this.schedules = schedules; this.executions = executions; this.jobs = jobs; this.targetValidator = targetValidator;
        this.liveEvents = liveEvents;
    }

    @Transactional(readOnly = true)
    public List<ScheduleResponse> list(UUID owner, boolean admin) {
        return (admin ? schedules.findAll() : schedules.findByOwnerIdOrderByCreatedAtDesc(owner)).stream()
                .map(ScheduleResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public ScheduleResponse get(UUID id, UUID owner, boolean admin) { return ScheduleResponse.from(owned(id, owner, admin)); }

    @Transactional
    public ScheduleResponse create(UUID owner, ScheduleRequest request) {
        var timing = validate(request.trigger());
        var type = targetValidator.validate(request.jobTemplate().target());
        var template = template(request.jobTemplate(), type);
        var schedule = new JobScheduleEntity(UUID.randomUUID(), owner, request.name().trim(), request.description(),
                timing.type(), timing.runAt(), timing.cron(), timing.zone(), timing.nextRunAt(),
                validateOverlap(request.overlapPolicy()), template);
        var response = ScheduleResponse.from(schedules.save(schedule));
        liveEvents.publish(owner, Map.of("type", "schedule.updated", "schedule", response));
        return response;
    }

    @Transactional
    public ScheduleResponse update(UUID id, UUID owner, ScheduleRequest request) {
        var schedule = owned(id, owner, false);
        var timing = validate(request.trigger());
        var type = targetValidator.validate(request.jobTemplate().target());
        schedule.update(request.name().trim(), request.description(), timing.type(), timing.runAt(), timing.cron(),
                timing.zone(), timing.nextRunAt(), validateOverlap(request.overlapPolicy()), template(request.jobTemplate(), type));
        var response = ScheduleResponse.from(schedule);
        liveEvents.publish(schedule.getOwnerId(), Map.of("type", "schedule.updated", "schedule", response));
        return response;
    }

    @Transactional
    public ScheduleResponse action(UUID id, UUID owner, String action) {
        var schedule = owned(id, owner, false);
        switch (action) {
            case "pause" -> {
                require("ACTIVE".equals(schedule.getStatus()), "Only active schedules can be paused");
                schedule.pause();
            }
            case "resume" -> {
                require("PAUSED".equals(schedule.getStatus()), "Only paused schedules can be resumed");
                var next = schedule.getScheduleType().equals("ONCE") ? schedule.getRunAt()
                        : nextCron(schedule.getCronExpression(), schedule.getTimezone(), Instant.now());
                if (next == null || !next.isAfter(Instant.now())) {
                    throw new ApiException(HttpStatus.CONFLICT, "SCHEDULE_EXPIRED", "This one-time schedule has already passed and must be edited");
                }
                schedule.resume(next);
            }
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_SCHEDULE_ACTION", "Unsupported schedule action");
        }
        var response = ScheduleResponse.from(schedule);
        liveEvents.publish(schedule.getOwnerId(), Map.of("type", "schedule.updated", "schedule", response));
        return response;
    }

    @Transactional
    public void delete(UUID id, UUID owner) {
        var schedule = owned(id, owner, false);
        schedule.pause();
        schedules.flush(); // Deactivate before removal so another poller cannot create an occurrence.
        schedules.delete(schedule); // Historical jobs and executions remain; their schedule FK is nullable.
        liveEvents.publish(schedule.getOwnerId(), Map.of("type", "schedule.deleted", "scheduleId", id.toString()));
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> upcoming(UUID owner, boolean admin, int limit) {
        if (limit < 1 || limit > 100) throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_LIMIT", "Limit must be between 1 and 100");
        return (admin ? schedules.findAll() : schedules.findByOwnerIdOrderByCreatedAtDesc(owner)).stream()
                .filter(s -> "ACTIVE".equals(s.getStatus()) && s.getNextRunAt() != null)
                .sorted(java.util.Comparator.comparing(JobScheduleEntity::getNextRunAt))
                .limit(limit)
                .map(s -> Map.<String, Object>of("scheduleId", s.getId().toString(), "scheduleName", s.getName(), "runAt", s.getNextRunAt()))
                .toList();
    }

    @Transactional
    public int dispatchDue(Instant now, int limit) {
        var due = schedules.findByStatusAndNextRunAtLessThanEqualOrderByNextRunAt("ACTIVE", now, PageRequest.of(0, limit));
        int dispatched = 0;
        for (var schedule : due) {
            var occurrence = schedule.getNextRunAt();
            var next = schedule.getScheduleType().equals("ONCE") ? null
                    : nextCron(schedule.getCronExpression(), schedule.getTimezone(), now);
            if (schedules.claimOccurrence(schedule.getId(), occurrence, next, now) != 1) continue;
            if ("SKIP".equals(schedule.getOverlapPolicy()) && schedules.hasRunningExecution(schedule.getId())) {
                schedule.recordRun(occurrence, next, null, "SKIPPED");
                dispatched++;
                continue;
            }
            var template = schedule.getJobTemplate();
            @SuppressWarnings("unchecked") var target = (Map<String, Object>) template.get("target");
            var jobId = UUID.randomUUID();
            var job = jobs.save(new JobEntity(jobId, schedule.getOwnerId(), schedule.getId(), schedule.getName(),
                    schedule.getDescription(), String.valueOf(template.get("type")), target,
                    JobStatus.QUEUED, JobPriority.valueOf(String.valueOf(template.get("priority"))),
                    ((Number) template.get("timeoutSeconds")).intValue(), ((Number) template.get("maxRetries")).intValue(),
                    ((Number) template.get("retryDelaySeconds")).intValue(), occurrence, occurrence));
            executions.save(new JobExecutionEntity(UUID.randomUUID(), jobId, schedule.getId(),
                    "schedule:" + schedule.getId() + ":" + occurrence, occurrence, "QUEUED", now));
            schedule.recordRun(occurrence, next, job.getId(), "CREATED");
            liveEvents.publish(schedule.getOwnerId(), Map.of("type", "job.created", "job", JobResponse.from(job)));
            liveEvents.publish(schedule.getOwnerId(), Map.of("type", "schedule.updated", "schedule", ScheduleResponse.from(schedule)));
            dispatched++;
        }
        return dispatched;
    }

    private JobScheduleEntity owned(UUID id, UUID owner, boolean admin) {
        return (admin ? schedules.findById(id) : schedules.findByIdAndOwnerId(id, owner))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SCHEDULE_NOT_FOUND", "Schedule was not found"));
    }

    private static Map<String, Object> template(ScheduleRequest.JobTemplate request, String type) {
        return Map.of("priority", request.priority().name(), "target", request.target(), "type", type,
                "timeoutSeconds", request.timeoutSeconds(), "maxRetries", request.maxRetries(),
                "retryDelaySeconds", request.retryDelaySeconds());
    }

    private static String validateOverlap(String policy) {
        if (!"SKIP".equals(policy) && !"ALLOW".equals(policy))
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_OVERLAP_POLICY", "Overlap policy must be SKIP or ALLOW");
        return policy;
    }

    private static Timing validate(ScheduleRequest.Trigger trigger) {
        var now = Instant.now();
        if ("ONCE".equals(trigger.type())) {
            if (trigger.runAt() == null || !trigger.runAt().isAfter(now))
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SCHEDULE_TIME", "One-time schedule must be in the future");
            return new Timing("ONCE", trigger.runAt(), null, "UTC", trigger.runAt());
        }
        if (!"CRON".equals(trigger.type()) || trigger.expression() == null || trigger.expression().length() > 120)
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CRON", "A valid CRON trigger is required");
        try {
            var zone = ZoneId.of(trigger.timezone());
            var normalized = normalizeCron(trigger.expression());
            CronExpression.parse(normalized);
            var next = CronExpression.parse(normalized).next(now.atZone(zone));
            if (next == null) throw new IllegalArgumentException("No future occurrence");
            return new Timing("CRON", null, trigger.expression(), zone.getId(), next.toInstant());
        } catch (Exception exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CRON", "Cron expression or timezone is invalid");
        }
    }

    private static Instant nextCron(String expression, String timezone, Instant after) {
        try {
            var parsed = CronExpression.parse(normalizeCron(expression));
            ZonedDateTime next = parsed.next(after.atZone(ZoneId.of(timezone)));
            return next == null ? null : next.toInstant();
        } catch (Exception exception) {
            throw new IllegalStateException("Stored schedule expression is invalid", exception);
        }
    }

    private static String normalizeCron(String expression) {
        var fields = expression.trim().split("\\s+");
        if (fields.length == 5) return "0 " + expression.trim();
        if (fields.length == 6) return expression.trim();
        throw new IllegalArgumentException("Cron expression must have five or six fields");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new ApiException(HttpStatus.CONFLICT, "INVALID_SCHEDULE_STATE", message);
    }
    private record Timing(String type, Instant runAt, String cron, String zone, Instant nextRunAt) { }
}
