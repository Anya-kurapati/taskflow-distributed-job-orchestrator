package com.taskflow.job.job;

import java.time.Instant;
import java.util.Map;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ScheduleRequest(
        @NotBlank @Size(min = 3, max = 100) String name,
        @Size(max = 500) String description,
        @NotNull @Valid Trigger trigger,
        @NotBlank String overlapPolicy,
        @NotNull @Valid JobTemplate jobTemplate) {
    public record Trigger(@NotBlank String type, Instant runAt, String expression, String timezone) { }
    public record JobTemplate(@NotNull JobPriority priority, @NotNull Map<String, Object> target,
            @NotNull @Min(1) @Max(86400) Integer timeoutSeconds,
            @NotNull @Min(0) @Max(10) Integer maxRetries,
            @NotNull @Min(0) @Max(3600) Integer retryDelaySeconds) { }
}
