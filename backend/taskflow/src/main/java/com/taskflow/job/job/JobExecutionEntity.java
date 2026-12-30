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
@Table(name = "job_executions")
public class JobExecutionEntity {

    @Id
    private UUID id;
    @Column(name = "job_id", nullable = false)
    private UUID jobId;
    @Column(name = "schedule_id")
    private UUID scheduleId;
    @Column(name = "idempotency_key", nullable = false, unique = true, length = 200)
    private String idempotencyKey;
    @Column(name = "scheduled_for", nullable = false)
    private Instant scheduledFor;
    @Column(nullable = false, length = 20)
    private String status;
    @Column(name = "queued_at")
    private Instant queuedAt;
    @Column(name = "started_at")
    private Instant startedAt;
    @Column(name = "completed_at")
    private Instant completedAt;
    @Column(name = "worker_id", length = 120)
    private String workerId;
    @Column(name = "lease_expires_at")
    private Instant leaseExpiresAt;
    @Column(name = "heartbeat_at")
    private Instant heartbeatAt;
    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> result;
    @Column(name = "error_code", length = 100)
    private String errorCode;
    @Column(name = "error_message", length = 2000)
    private String errorMessage;
    @Version
    private long version;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected JobExecutionEntity() { }

    public JobExecutionEntity(UUID id, UUID jobId, UUID scheduleId, String idempotencyKey,
            Instant scheduledFor, String status, Instant queuedAt) {
        this.id = id;
        this.jobId = jobId;
        this.scheduleId = scheduleId;
        this.idempotencyKey = idempotencyKey;
        this.scheduledFor = scheduledFor;
        this.status = status;
        this.queuedAt = queuedAt;
    }

    @PrePersist
    void beforeInsert() { var now = Instant.now(); createdAt = now; updatedAt = now; }
    @PreUpdate
    void beforeUpdate() { updatedAt = Instant.now(); }

    public void cancel(Instant at) {
        this.status = "CANCELLED";
        this.completedAt = at;
        this.leaseExpiresAt = null;
    }

    public void finish(String status, Instant at, String code, String message, Map<String, Object> result) {
        this.status = status;
        this.completedAt = at;
        this.errorCode = code;
        this.errorMessage = message;
        this.result = result;
        this.leaseExpiresAt = null;
    }

    public void retryAt(Instant at, String code, String message) {
        this.status = "RETRY_WAIT";
        this.scheduledFor = at;
        this.errorCode = code;
        this.errorMessage = message;
        this.leaseExpiresAt = null;
        this.workerId = null;
        this.startedAt = null;
    }

    public void markRecovered(Instant at) {
        this.status = "RETRY_WAIT";
        this.scheduledFor = at;
        this.errorCode = "WORKER_LOST";
        this.errorMessage = "Worker lease expired; execution will be retried";
        this.leaseExpiresAt = null;
        this.workerId = null;
        this.startedAt = null;
    }

    public UUID getId() { return id; }
    public UUID getJobId() { return jobId; }
    public Instant getScheduledFor() { return scheduledFor; }
    public String getStatus() { return status; }
    public Instant getQueuedAt() { return queuedAt; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getLeaseExpiresAt() { return leaseExpiresAt; }
    public Instant getCompletedAt() { return completedAt; }
    public String getWorkerId() { return workerId; }
    public int getAttemptCount() { return attemptCount; }
    public Map<String, Object> getResult() { return result; }
    public String getErrorCode() { return errorCode; }
    public String getErrorMessage() { return errorMessage; }
}
