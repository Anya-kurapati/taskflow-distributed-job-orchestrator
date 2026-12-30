package com.taskflow.job.job;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.taskflow.job.common.ApiException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class JobService {

    private final JobRepository jobs;
    private final JobExecutionRepository executions;
    private final JobExecutionAttemptRepository attempts;
    private final JobTargetValidator targetValidator;
    private final ObjectMapper objectMapper;
    private final LiveEventPublisher liveEvents;
    private final ExecutionCancellationRegistry cancellations;

    public JobService(JobRepository jobs, JobExecutionRepository executions,
            JobExecutionAttemptRepository attempts, JobTargetValidator targetValidator, ObjectMapper objectMapper,
            LiveEventPublisher liveEvents, ExecutionCancellationRegistry cancellations) {
        this.jobs = jobs;
        this.executions = executions;
        this.attempts = attempts;
        this.targetValidator = targetValidator;
        this.objectMapper = objectMapper;
        this.liveEvents = liveEvents;
        this.cancellations = cancellations;
    }

    @Transactional
    public JobResponse create(UUID ownerId, CreateJobRequest request) {
        var type = targetValidator.validate(request.target());
        validateTargetSize(request.target());
        var now = Instant.now();
        var scheduledAt = request.scheduledAt();
        if (scheduledAt != null && !scheduledAt.isAfter(now)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SCHEDULED_TIME", "Scheduled time must be in the future");
        }
        var scheduled = scheduledAt != null;
        var job = new JobEntity(UUID.randomUUID(), ownerId, request.name().trim(), request.description(), type,
                request.target(), scheduled ? JobStatus.SCHEDULED : JobStatus.QUEUED, request.priority(),
                request.timeoutSeconds(), request.maxRetries(), request.retryDelaySeconds(), scheduledAt,
                scheduledAt);
        // IDs are assigned before persistence, so Spring Data may merge this
        // entity and return a managed copy. Use that copy so @PrePersist fields
        // such as createdAt and updatedAt are present in the API response.
        job = jobs.save(job);
        executions.save(new JobExecutionEntity(UUID.randomUUID(), job.getId(), null,
                "manual:" + UUID.randomUUID(), scheduled ? scheduledAt : now,
                scheduled ? "PENDING" : "QUEUED", scheduled ? null : now));
        liveEvents.publish(ownerId, Map.of("type", "job.created", "job", JobResponse.from(job)));
        return JobResponse.from(job);
    }

    @Transactional(readOnly = true)
    public PageResponse<JobResponse> list(UUID ownerId, boolean administrator, String search, JobStatus status,
            String type, String sort, int page, int pageSize) {
        if (page < 1 || pageSize < 1 || pageSize > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE", "Page must be positive and page size must be between 1 and 100");
        }
        if (search != null && search.length() > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SEARCH_TOO_LONG", "Search text must not exceed 100 characters");
        }
        var direction = switch (sort == null ? "createdAt:desc" : sort) {
            case "createdAt:desc" -> Sort.Direction.DESC;
            case "createdAt:asc" -> Sort.Direction.ASC;
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SORT", "Supported sort values are createdAt:asc and createdAt:desc");
        };
        Specification<JobEntity> specification = (root, query, builder) -> builder.conjunction();
        if (!administrator) {
            specification = specification.and((root, query, builder) -> builder.equal(root.get("ownerId"), ownerId));
        }
        if (status != null) {
            specification = specification.and((root, query, builder) -> builder.equal(root.get("status"), status));
        }
        if (type != null && !type.isBlank()) {
            specification = specification.and((root, query, builder) -> builder.equal(root.get("type"), type));
        }
        if (search != null && !search.isBlank()) {
            var pattern = "%" + search.toLowerCase(java.util.Locale.ROOT) + "%";
            specification = specification.and((root, query, builder) -> builder.or(
                    builder.like(builder.lower(root.get("name")), pattern),
                    builder.like(builder.lower(root.get("description")), pattern)));
        }
        var pageRequest = PageRequest.of(page - 1, pageSize, Sort.by(direction, "createdAt"));
        return PageResponse.from(jobs.findAll(specification, pageRequest), JobResponse::from);
    }

    @Transactional(readOnly = true)
    public JobResponse get(UUID id, UUID ownerId, boolean administrator) {
        return JobResponse.from(findOwned(id, ownerId, administrator));
    }

    @Transactional(readOnly = true)
    public List<JobExecutionResponse> executions(UUID id, UUID ownerId, boolean administrator) {
        findOwned(id, ownerId, administrator);
        var rows = executions.findByJobIdOrderByCreatedAtDesc(id);
        if (rows.isEmpty()) return List.of();
        var ids = rows.stream().map(JobExecutionEntity::getId).toList();
        var executionsById = rows.stream().collect(java.util.stream.Collectors.toMap(JobExecutionEntity::getId, item -> item));
        return attempts.findByExecutionIdInOrderByAttemptNumberDesc(ids).stream()
                .map(attempt -> JobExecutionResponse.from(executionsById.get(attempt.getExecutionId()), attempt))
                .toList();
    }

    @Transactional
    public JobResponse action(UUID id, UUID ownerId, boolean administrator, String action) {
        var job = findOwned(id, ownerId, administrator);
        var now = Instant.now();
        switch (action) {
            case "pause" -> {
                require(job.getStatus() == JobStatus.PENDING || job.getStatus() == JobStatus.SCHEDULED
                                || job.getStatus() == JobStatus.QUEUED,
                        "A " + job.getStatus().name().toLowerCase() + " job cannot be paused");
                job.setStatus(JobStatus.PAUSED);
            }
            case "resume" -> {
                require(job.getStatus() == JobStatus.PAUSED, "A " + job.getStatus().name().toLowerCase() + " job cannot be resumed");
                job.setStatus(job.getNextRunAt() != null && job.getNextRunAt().isAfter(now)
                        ? JobStatus.SCHEDULED : JobStatus.QUEUED);
            }
            case "cancel" -> {
                require(job.getStatus() == JobStatus.PENDING || job.getStatus() == JobStatus.SCHEDULED
                                || job.getStatus() == JobStatus.QUEUED || job.getStatus() == JobStatus.RUNNING
                                || job.getStatus() == JobStatus.PAUSED,
                        "A " + job.getStatus().name().toLowerCase() + " job cannot be cancelled");
                job.setStatus(JobStatus.CANCELLED);
                job.setCompletedAt(now);
                for (var execution : executions.findByJobIdOrderByCreatedAtDesc(id)) {
                    if (List.of("PENDING", "QUEUED", "RUNNING", "RETRY_WAIT").contains(execution.getStatus())) {
                        var wasRunning = "RUNNING".equals(execution.getStatus());
                        execution.cancel(now);
                        if (wasRunning) cancellations.cancel(execution.getId());
                        attempts.findByExecutionIdAndAttemptNumber(execution.getId(), execution.getAttemptCount())
                                .filter(attempt -> "RUNNING".equals(attempt.getStatus()))
                                .ifPresent(attempt -> attempt.finish("CANCELLED", now, "CANCELLED", "Job was cancelled", null));
                    }
                }
            }
            case "retry" -> {
                require(job.getStatus() == JobStatus.FAILED, "Only failed jobs can be retried");
                job.setStatus(JobStatus.QUEUED);
                job.setCompletedAt(null);
                job.setStartedAt(null);
                job.setLastError(null);
                job.setNextRunAt(now);
                executions.save(new JobExecutionEntity(UUID.randomUUID(), job.getId(), job.getScheduleId(),
                        "manual-retry:" + UUID.randomUUID(), now, "QUEUED", now));
            }
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_JOB_ACTION", "Unsupported job action");
        }
        liveEvents.publish(job.getOwnerId(), Map.of("type", "job.updated", "job", JobResponse.from(job)));
        return JobResponse.from(job);
    }

    private JobEntity findOwned(UUID id, UUID ownerId, boolean administrator) {
        return (administrator ? jobs.findById(id) : jobs.findByIdAndOwnerId(id, ownerId))
                .map(job -> job)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "JOB_NOT_FOUND", "Job was not found"));
    }

    private void validateTargetSize(Map<String, Object> target) {
        try {
            var size = objectMapper.writeValueAsString(target).getBytes(StandardCharsets.UTF_8).length;
            if (size > 64 * 1024) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "PAYLOAD_TOO_LARGE", "Job target must not exceed 64 KiB");
            }
        } catch (ApiException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TARGET", "Job target could not be serialized");
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new ApiException(HttpStatus.CONFLICT, "INVALID_JOB_STATE", message);
    }
}
