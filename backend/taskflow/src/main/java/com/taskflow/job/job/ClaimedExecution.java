package com.taskflow.job.job;

import java.util.Map;
import java.util.UUID;

public record ClaimedExecution(UUID executionId, UUID jobId, String type, Map<String, Object> target,
        int attempt, int timeoutSeconds, int maxRetries, int retryDelaySeconds) { }
