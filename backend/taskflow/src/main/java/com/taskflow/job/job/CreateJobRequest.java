package com.taskflow.job.job;

import java.time.Instant;
import java.util.Map;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateJobRequest(
        @NotBlank @Size(min = 3, max = 100) String name,
        @Size(max = 500) String description,
        @NotNull JobPriority priority,
        @NotNull Map<String, Object> target,
        Instant scheduledAt,
        @NotNull @Min(1) @Max(86_400) Integer timeoutSeconds,
        @NotNull @Min(0) @Max(10) Integer maxRetries,
        @NotNull @Min(0) @Max(3_600) Integer retryDelaySeconds) {
}
