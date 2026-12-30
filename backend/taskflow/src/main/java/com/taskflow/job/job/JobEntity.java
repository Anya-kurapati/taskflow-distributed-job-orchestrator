package com.taskflow.job.job;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "jobs")
public class JobEntity {

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(name = "schedule_id")
    private UUID scheduleId;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 500)
    private String description;

    @Column(name = "job_type", nullable = false, length = 120)
    private String type;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> target;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private JobStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private JobPriority priority;

    @Column(name = "timeout_seconds", nullable = false)
    private int timeoutSeconds;

    @Column(name = "max_retries", nullable = false)
    private int maxRetries;

    @Column(name = "retry_delay_seconds", nullable = false)
    private int retryDelaySeconds;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "scheduled_at")
    private Instant scheduledAt;

    @Column(name = "next_run_at")
    private Instant nextRunAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "last_error", columnDefinition = "jsonb")
    private Map<String, Object> lastError;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected JobEntity() {
    }

    public JobEntity(UUID id, UUID ownerId, String name, String description, String type,
            Map<String, Object> target, JobStatus status, JobPriority priority, int timeoutSeconds,
            int maxRetries, int retryDelaySeconds, Instant scheduledAt, Instant nextRunAt) {
        this.id = id;
        this.ownerId = ownerId;
        this.name = name;
        this.description = description;
        this.type = type;
        this.target = target;
        this.status = status;
        this.priority = priority;
        this.timeoutSeconds = timeoutSeconds;
        this.maxRetries = maxRetries;
        this.retryDelaySeconds = retryDelaySeconds;
        this.scheduledAt = scheduledAt;
        this.nextRunAt = nextRunAt;
    }

    public JobEntity(UUID id, UUID ownerId, UUID scheduleId, String name, String description, String type,
            Map<String, Object> target, JobStatus status, JobPriority priority, int timeoutSeconds,
            int maxRetries, int retryDelaySeconds, Instant scheduledAt, Instant nextRunAt) {
        this(id, ownerId, name, description, type, target, status, priority, timeoutSeconds, maxRetries,
                retryDelaySeconds, scheduledAt, nextRunAt);
        this.scheduleId = scheduleId;
    }

    @PrePersist
    void beforeInsert() {
        var now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void beforeUpdate() { updatedAt = Instant.now(); }

    public void setStatus(JobStatus status) { this.status = status; }
    public void setAttempts(int attempts) { this.attempts = attempts; }
    public void setNextRunAt(Instant nextRunAt) { this.nextRunAt = nextRunAt; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
    public void setLastError(Map<String, Object> lastError) { this.lastError = lastError; }
    public UUID getId() { return id; }
    public UUID getOwnerId() { return ownerId; }
    public UUID getScheduleId() { return scheduleId; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getType() { return type; }
    public Map<String, Object> getTarget() { return target; }
    public JobStatus getStatus() { return status; }
    public JobPriority getPriority() { return priority; }
    public int getTimeoutSeconds() { return timeoutSeconds; }
    public int getMaxRetries() { return maxRetries; }
    public int getRetryDelaySeconds() { return retryDelaySeconds; }
    public int getAttempts() { return attempts; }
    public Instant getScheduledAt() { return scheduledAt; }
    public Instant getNextRunAt() { return nextRunAt; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public Map<String, Object> getLastError() { return lastError; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
