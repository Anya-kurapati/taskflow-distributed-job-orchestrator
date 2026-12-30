package com.taskflow.job.job;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

public record JobExecutionResponse(
        String id,
        String jobId,
        int attempt,
        String status,
        Instant startedAt,
        Instant finishedAt,
        Long durationMs,
        String workerId,
        Map<String, Object> result,
        Map<String, Object> error) {

    public static JobExecutionResponse from(JobExecutionEntity execution, JobExecutionAttemptEntity attempt) {
        var started = attempt == null ? execution.getStartedAt() : attempt.getStartedAt();
        var finished = attempt == null ? execution.getCompletedAt() : attempt.getCompletedAt();
        var duration = started == null || finished == null ? null : Duration.between(started, finished).toMillis();
        var error = attempt != null && attempt.getErrorMessage() != null
                ? Map.<String, Object>of("message", attempt.getErrorMessage(), "code", attempt.getErrorCode() == null ? "EXECUTION_FAILED" : attempt.getErrorCode())
                : execution.getErrorMessage() == null ? null
                : Map.<String, Object>of("message", execution.getErrorMessage(), "code", execution.getErrorCode());
        var result = attempt == null ? execution.getResult() : attempt.getResult();
        return new JobExecutionResponse(attempt == null ? execution.getId().toString() : attempt.getId().toString(),
                execution.getJobId().toString(), attempt == null ? Math.max(1, execution.getAttemptCount()) : attempt.getAttemptNumber(),
                attempt == null ? execution.getStatus() : attempt.getStatus(), started, finished, duration,
                execution.getWorkerId(), result, error);
    }
}
