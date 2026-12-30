package com.taskflow.job.job;

import java.util.Optional;
import java.util.UUID;
import java.util.Collection;
import java.util.List;
import java.time.Instant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JobRepository extends JpaRepository<JobEntity, UUID>, JpaSpecificationExecutor<JobEntity> {
    Optional<JobEntity> findByIdAndOwnerId(UUID id, UUID ownerId);

    long countByOwnerId(UUID ownerId);
    long countByOwnerIdAndStatusIn(UUID ownerId, Collection<JobStatus> statuses);
    long countByStatusIn(Collection<JobStatus> statuses);
    @Query("select function('date_trunc', 'hour', j.completedAt) as bucket, j.status as status, count(j) as total "
            + "from JobEntity j where j.ownerId = :ownerId and j.completedAt >= :from and j.status in :statuses "
            + "group by function('date_trunc', 'hour', j.completedAt), j.status")
    List<TrendBucket> countHourlyTrendBucketsByOwner(@Param("ownerId") UUID ownerId, @Param("from") Instant from,
            @Param("statuses") Collection<JobStatus> statuses);

    @Query("select function('date_trunc', 'day', j.completedAt) as bucket, j.status as status, count(j) as total "
            + "from JobEntity j where j.ownerId = :ownerId and j.completedAt >= :from and j.status in :statuses "
            + "group by function('date_trunc', 'day', j.completedAt), j.status")
    List<TrendBucket> countDailyTrendBucketsByOwner(@Param("ownerId") UUID ownerId, @Param("from") Instant from,
            @Param("statuses") Collection<JobStatus> statuses);

    @Query("select function('date_trunc', 'hour', j.completedAt) as bucket, j.status as status, count(j) as total "
            + "from JobEntity j where j.completedAt >= :from and j.status in :statuses "
            + "group by function('date_trunc', 'hour', j.completedAt), j.status")
    List<TrendBucket> countHourlyTrendBuckets(@Param("from") Instant from, @Param("statuses") Collection<JobStatus> statuses);

    @Query("select function('date_trunc', 'day', j.completedAt) as bucket, j.status as status, count(j) as total "
            + "from JobEntity j where j.completedAt >= :from and j.status in :statuses "
            + "group by function('date_trunc', 'day', j.completedAt), j.status")
    List<TrendBucket> countDailyTrendBuckets(@Param("from") Instant from, @Param("statuses") Collection<JobStatus> statuses);
    List<JobEntity> findTop100ByOwnerIdAndStartedAtIsNotNullOrderByStartedAtDesc(UUID ownerId);
    List<JobEntity> findTop100ByStartedAtIsNotNullOrderByStartedAtDesc();

    @Query("select j from JobEntity j where j.id = :id")
    Optional<JobEntity> findForExecution(UUID id);
}
