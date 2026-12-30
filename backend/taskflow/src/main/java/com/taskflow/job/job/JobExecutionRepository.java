package com.taskflow.job.job;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;

public interface JobExecutionRepository extends JpaRepository<JobExecutionEntity, UUID> {
    List<JobExecutionEntity> findByJobIdOrderByCreatedAtDesc(UUID jobId);
    List<JobExecutionEntity> findByStatusAndLeaseExpiresAtBefore(String status, java.time.Instant before);

    @Query("select e.id from JobExecutionEntity e where e.status in ('PENDING','QUEUED','RETRY_WAIT') and e.scheduledFor <= :now order by e.scheduledFor, e.createdAt")
    List<UUID> findDueIds(@Param("now") java.time.Instant now, Pageable pageable);

    @Modifying
    @Transactional
    @Query(value = "update job_executions set status='RUNNING', started_at=:now, heartbeat_at=:now, lease_expires_at=:leaseUntil, worker_id=:worker, attempt_count=attempt_count+1, error_code=null, error_message=null, updated_at=:now where id=:id and status in ('PENDING','QUEUED','RETRY_WAIT') and scheduled_for <= :now and job_id in (select j.id from jobs j where j.status in ('QUEUED','SCHEDULED'))", nativeQuery = true)
    int claim(@Param("id") UUID id, @Param("now") java.time.Instant now,
            @Param("leaseUntil") java.time.Instant leaseUntil, @Param("worker") String worker);

    @Modifying
    @Transactional
    @Query(value = "update job_executions set status='RETRY_WAIT', scheduled_for=:now, error_code='WORKER_LOST', error_message='Worker lease expired; execution will be retried', lease_expires_at=null, worker_id=null, updated_at=:now where status='RUNNING' and lease_expires_at < :now", nativeQuery = true)
    int recoverExpiredLeases(@Param("now") java.time.Instant now);

    @Modifying
    @Transactional
    @Query(value = "update job_executions set heartbeat_at=:now, lease_expires_at=:leaseUntil, updated_at=:now where id=:id and status='RUNNING' and worker_id=:worker", nativeQuery = true)
    int heartbeat(@Param("id") UUID id, @Param("worker") String worker,
            @Param("now") java.time.Instant now, @Param("leaseUntil") java.time.Instant leaseUntil);
}
