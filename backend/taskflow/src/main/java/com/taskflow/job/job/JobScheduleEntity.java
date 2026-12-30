package com.taskflow.job.job;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "job_schedules")
public class JobScheduleEntity {
    @Id private UUID id;
    @Column(name = "owner_id", nullable = false) private UUID ownerId;
    @Column(nullable = false, length = 100) private String name;
    @Column(length = 500) private String description;
    @Column(name = "schedule_type", nullable = false, length = 10) private String scheduleType;
    @Column(name = "run_at") private Instant runAt;
    @Column(name = "cron_expression", length = 120) private String cronExpression;
    @Column(nullable = false, length = 80) private String timezone;
    @Column(name = "next_run_at") private Instant nextRunAt;
    @Column(name = "last_run_at") private Instant lastRunAt;
    @Column(nullable = false, length = 20) private String status;
    @Column(name = "overlap_policy", nullable = false, length = 10) private String overlapPolicy;
    @JdbcTypeCode(SqlTypes.JSON) @Column(name = "job_template", nullable = false, columnDefinition = "jsonb") private Map<String, Object> jobTemplate;
    @Column(name = "last_job_id") private UUID lastJobId;
    @Column(name = "last_run_outcome", length = 10) private String lastRunOutcome;
    @Version private long version;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;

    protected JobScheduleEntity() { }

    public JobScheduleEntity(UUID id, UUID ownerId, String name, String description, String scheduleType,
            Instant runAt, String cronExpression, String timezone, Instant nextRunAt, String overlapPolicy,
            Map<String, Object> jobTemplate) {
        this.id = id; this.ownerId = ownerId; this.name = name; this.description = description;
        this.scheduleType = scheduleType; this.runAt = runAt; this.cronExpression = cronExpression;
        this.timezone = timezone; this.nextRunAt = nextRunAt; this.status = "ACTIVE";
        this.overlapPolicy = overlapPolicy; this.jobTemplate = jobTemplate;
    }

    @PrePersist void beforeInsert() { var now = Instant.now(); createdAt = now; updatedAt = now; }
    @PreUpdate void beforeUpdate() { updatedAt = Instant.now(); }
    public void update(String name, String description, String type, Instant runAt, String cron, String timezone,
            Instant nextRun, String overlapPolicy, Map<String, Object> template) {
        this.name = name; this.description = description; this.scheduleType = type; this.runAt = runAt;
        this.cronExpression = cron; this.timezone = timezone; this.nextRunAt = nextRun;
        this.overlapPolicy = overlapPolicy; this.jobTemplate = template; this.status = "ACTIVE";
    }
    public void pause() { status = "PAUSED"; nextRunAt = null; }
    public void resume(Instant next) { status = "ACTIVE"; nextRunAt = next; }
    public void remove() { status = "COMPLETED"; nextRunAt = null; }
    public void recordRun(Instant scheduledAt, Instant next, UUID jobId, String outcome) {
        lastRunAt = scheduledAt; nextRunAt = next; lastJobId = jobId; lastRunOutcome = outcome;
        if (next == null) status = "COMPLETED";
    }
    public UUID getId() { return id; }
    public UUID getOwnerId() { return ownerId; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getScheduleType() { return scheduleType; }
    public Instant getRunAt() { return runAt; }
    public String getCronExpression() { return cronExpression; }
    public String getTimezone() { return timezone; }
    public Instant getNextRunAt() { return nextRunAt; }
    public Instant getLastRunAt() { return lastRunAt; }
    public String getStatus() { return status; }
    public String getOverlapPolicy() { return overlapPolicy; }
    public Map<String, Object> getJobTemplate() { return jobTemplate; }
    public UUID getLastJobId() { return lastJobId; }
    public String getLastRunOutcome() { return lastRunOutcome; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
