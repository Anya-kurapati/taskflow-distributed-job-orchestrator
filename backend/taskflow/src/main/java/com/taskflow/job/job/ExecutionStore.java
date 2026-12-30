package com.taskflow.job.job;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Database transactions for claiming and completing a single execution attempt. */
@Service
public class ExecutionStore {
    private final JobExecutionRepository executions;
    private final JobRepository jobs;
    private final JobExecutionAttemptRepository attempts;
    private final LiveEventPublisher liveEvents;

    public ExecutionStore(JobExecutionRepository executions, JobRepository jobs, JobExecutionAttemptRepository attempts,
            LiveEventPublisher liveEvents) {
        this.executions = executions;
        this.jobs = jobs;
        this.attempts = attempts;
        this.liveEvents = liveEvents;
    }

    @Transactional
    public ClaimedExecution claim(UUID executionId, String workerId, Instant now, int leaseSeconds) {
        if (executions.claim(executionId, now, now.plusSeconds(leaseSeconds), workerId) != 1) return null;
        var execution = executions.findById(executionId).orElseThrow();
        var job = jobs.findForExecution(execution.getJobId()).orElseThrow();
        job.setStatus(JobStatus.RUNNING);
        job.setAttempts(job.getAttempts() + 1);
        job.setStartedAt(now);
        job.setCompletedAt(null);
        var attempt = attempts.save(new JobExecutionAttemptEntity(UUID.randomUUID(), executionId, execution.getAttemptCount(), now));
        liveEvents.publish(job.getOwnerId(), Map.of("type", "job.started", "job", JobResponse.from(job),
                "execution", JobExecutionResponse.from(execution, attempt)));
        return new ClaimedExecution(executionId, job.getId(), job.getType(), job.getTarget(),
                execution.getAttemptCount(), job.getTimeoutSeconds(), job.getMaxRetries(), job.getRetryDelaySeconds());
    }

    @Transactional
    public void succeed(ClaimedExecution claimed, Map<String, Object> result) {
        var execution = executions.findById(claimed.executionId()).orElseThrow();
        var attempt = attempts.findByExecutionIdAndAttemptNumber(claimed.executionId(), claimed.attempt()).orElseThrow();
        if (!"RUNNING".equals(execution.getStatus()) || !"RUNNING".equals(attempt.getStatus())) return;
        var now = Instant.now();
        attempt.finish("SUCCEEDED", now, null, null, result);
        execution.finish("SUCCEEDED", now, null, null, result);
        var job = jobs.findForExecution(claimed.jobId()).orElseThrow();
        if (job.getStatus() == JobStatus.RUNNING) {
            job.setStatus(JobStatus.COMPLETED);
            job.setCompletedAt(now);
            job.setLastError(null);
        }
        liveEvents.publish(job.getOwnerId(), Map.of("type", "job.completed", "job", JobResponse.from(job)));
    }

    @Transactional
    public void fail(ClaimedExecution claimed, String code, String message, boolean timedOut) {
        var execution = executions.findById(claimed.executionId()).orElseThrow();
        var attempt = attempts.findByExecutionIdAndAttemptNumber(claimed.executionId(), claimed.attempt()).orElseThrow();
        if (!"RUNNING".equals(execution.getStatus()) || !"RUNNING".equals(attempt.getStatus())) return;
        var now = Instant.now();
        var safeMessage = message == null ? "Task failed" : message.substring(0, Math.min(message.length(), 2000));
        var retry = claimed.attempt() <= claimed.maxRetries();
        var failureStatus = timedOut ? "TIMED_OUT" : "FAILED";
        attempt.finish(failureStatus, now, code, safeMessage, null);
        var job = jobs.findForExecution(claimed.jobId()).orElseThrow();
        if (retry) {
            var exponent = Math.min(10, Math.max(0, claimed.attempt() - 1));
            var baseDelay = Math.min(3600L, (long) claimed.retryDelaySeconds() * (1L << exponent));
            var jitter = baseDelay == 0 ? 0 : java.util.concurrent.ThreadLocalRandom.current().nextLong(Math.max(1, baseDelay / 4 + 1));
            var retryAt = now.plusSeconds(baseDelay + jitter);
            execution.retryAt(retryAt, code, safeMessage);
            if (job.getStatus() == JobStatus.RUNNING) {
                job.setStatus(JobStatus.QUEUED);
                job.setNextRunAt(retryAt);
                job.setLastError(Map.of("code", code, "message", safeMessage));
            }
            liveEvents.publish(job.getOwnerId(), Map.of("type", "job.retry_scheduled", "job", JobResponse.from(job),
                    "error", Map.of("code", code, "message", safeMessage), "attempt", claimed.attempt(),
                    "nextRunAt", retryAt.toString()));
        } else {
            execution.finish("DEAD_LETTERED", now, code, safeMessage, null);
            if (job.getStatus() == JobStatus.RUNNING) {
                job.setStatus(JobStatus.FAILED);
                job.setCompletedAt(now);
                job.setLastError(Map.of("code", code, "message", safeMessage));
            }
            liveEvents.publish(job.getOwnerId(), Map.of("type", "job.failed", "job", JobResponse.from(job),
                    "error", Map.of("code", code, "message", safeMessage)));
        }
    }

    @Transactional
    public int recoverExpiredLeases(Instant now) {
        var expired = executions.findByStatusAndLeaseExpiresAtBefore("RUNNING", now);
        for (var execution : expired) {
            var job = jobs.findForExecution(execution.getJobId()).orElseThrow();
            attempts.findByExecutionIdAndAttemptNumber(execution.getId(), execution.getAttemptCount())
                    .filter(a -> "RUNNING".equals(a.getStatus()))
                    .ifPresent(a -> a.finish("FAILED", now, "WORKER_LOST", "Worker lease expired", null));
            if (execution.getAttemptCount() <= job.getMaxRetries()) {
                execution.markRecovered(now);
                if (job.getStatus() == JobStatus.RUNNING) { job.setStatus(JobStatus.QUEUED); job.setNextRunAt(now); }
                liveEvents.publish(job.getOwnerId(), Map.of("type", "job.retry_scheduled", "job", JobResponse.from(job),
                        "error", Map.of("code", "WORKER_LOST", "message", "Worker lease expired"),
                        "attempt", execution.getAttemptCount(), "nextRunAt", now.toString()));
            } else {
                execution.finish("DEAD_LETTERED", now, "WORKER_LOST", "Worker lease expired after retry limit", null);
                if (job.getStatus() == JobStatus.RUNNING) {
                    job.setStatus(JobStatus.FAILED);
                    job.setCompletedAt(now);
                    job.setLastError(Map.of("code", "WORKER_LOST", "message", "Worker lease expired after retry limit"));
                }
                liveEvents.publish(job.getOwnerId(), Map.of("type", "job.failed", "job", JobResponse.from(job),
                        "error", Map.of("code", "WORKER_LOST", "message", "Worker lease expired after retry limit")));
            }
        }
        return expired.size();
    }
}
