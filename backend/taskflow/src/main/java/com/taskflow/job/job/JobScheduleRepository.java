package com.taskflow.job.job;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JobScheduleRepository extends JpaRepository<JobScheduleEntity, UUID> {
    List<JobScheduleEntity> findByOwnerIdOrderByCreatedAtDesc(UUID ownerId);
    Optional<JobScheduleEntity> findByIdAndOwnerId(UUID id, UUID ownerId);
    List<JobScheduleEntity> findByStatusAndNextRunAtLessThanEqualOrderByNextRunAt(String status, Instant now, Pageable pageable);

    @Modifying
    @Query(value = "update job_schedules set next_run_at=:next, last_run_at=:occurrence, updated_at=:now where id=:id and status='ACTIVE' and next_run_at=:occurrence", nativeQuery = true)
    int claimOccurrence(@Param("id") UUID id, @Param("occurrence") Instant occurrence,
            @Param("next") Instant next, @Param("now") Instant now);

    @Query(value = "select count(*) > 0 from job_executions where schedule_id=:scheduleId and status='RUNNING'", nativeQuery = true)
    boolean hasRunningExecution(@Param("scheduleId") UUID scheduleId);
}
