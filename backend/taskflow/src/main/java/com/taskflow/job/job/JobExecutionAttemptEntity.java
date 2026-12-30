package com.taskflow.job.job;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "job_execution_attempts")
public class JobExecutionAttemptEntity {

    @Id
    private UUID id;
    @Column(name = "execution_id", nullable = false)
    private UUID executionId;
    @Column(name = "attempt_number", nullable = false)
    private int attemptNumber;
    @Column(nullable = false, length = 20)
    private String status;
    @Column(name = "started_at", nullable = false)
    private Instant startedAt;
    @Column(name = "completed_at")
    private Instant completedAt;
    @Column(name = "error_code", length = 100)
    private String errorCode;
    @Column(name = "error_message", length = 2000)
    private String errorMessage;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> result;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected JobExecutionAttemptEntity() { }

    public JobExecutionAttemptEntity(UUID id, UUID executionId, int attemptNumber, Instant startedAt) {
        this.id = id;
        this.executionId = executionId;
        this.attemptNumber = attemptNumber;
        this.status = "RUNNING";
        this.startedAt = startedAt;
    }

    public void finish(String status, Instant at, String code, String message, Map<String, Object> result) {
        this.status = status;
        this.completedAt = at;
        this.errorCode = code;
        this.errorMessage = message;
        this.result = result;
    }

    @PrePersist
    void beforeInsert() { createdAt = Instant.now(); }

    public UUID getId() { return id; }
    public UUID getExecutionId() { return executionId; }
    public int getAttemptNumber() { return attemptNumber; }
    public String getStatus() { return status; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public String getErrorCode() { return errorCode; }
    public String getErrorMessage() { return errorMessage; }
    public Map<String, Object> getResult() { return result; }
}
