package com.taskflow.job.job;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface JobExecutionAttemptRepository extends JpaRepository<JobExecutionAttemptEntity, UUID> {
    List<JobExecutionAttemptEntity> findByExecutionIdInOrderByAttemptNumberDesc(Collection<UUID> executionIds);
    java.util.Optional<JobExecutionAttemptEntity> findByExecutionIdAndAttemptNumber(UUID executionId, int attemptNumber);
}
