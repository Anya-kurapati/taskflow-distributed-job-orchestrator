package com.taskflow.job.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.sql.Timestamp;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.taskflow.job.user.UserEntity;
import com.taskflow.job.user.UserRepository;
import com.taskflow.job.user.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.context.support.DirtiesContextTestExecutionListener;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(properties = { "taskflow.worker.enabled=true", "taskflow.worker.poll-delay-ms=60000",
        "taskflow.worker.heartbeat-delay-ms=60000" })
@ActiveProfiles("test")
@TestExecutionListeners(listeners = { DependencyInjectionTestExecutionListener.class,
        DirtiesContextTestExecutionListener.class }, mergeMode = TestExecutionListeners.MergeMode.REPLACE_DEFAULTS)
class ExecutionWorkerPoolIntegrationTests {
    @Autowired private UserRepository users;
    @Autowired private JobRepository jobs;
    @Autowired private JobExecutionRepository executions;
    @Autowired private JobExecutionAttemptRepository attempts;
    @Autowired private ExecutionStore store;
    @Autowired private ExecutionWorkerPool pool;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void clearData() {
        jobs.deleteAllInBatch();
        users.deleteAllInBatch();
    }

    @Test
    void independentWorkersCannotClaimTheSameExecution() throws Exception {
        var execution = createQueuedExecution();
        var start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> claimAfter(start, execution));
            var second = workers.submit(() -> claimAfter(start, execution));
            start.countDown();
            var claims = (first.get(10, TimeUnit.SECONDS) == null ? 0 : 1)
                    + (second.get(10, TimeUnit.SECONDS) == null ? 0 : 1);
            assertThat(claims).isEqualTo(1);
        }
        assertThat(executions.findById(execution).orElseThrow().getStatus()).isEqualTo("RUNNING");
        assertThat(attempts.findByExecutionIdInOrderByAttemptNumberDesc(java.util.List.of(execution))).hasSize(1);
    }

    @Test
    void queuedTaskRunsAndPersistsDryRunResultAndAttempt() throws Exception {
        var executionId = createQueuedExecution();
        assertThat(pool.dispatchAvailable()).isEqualTo(1);

        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline
                && !"SUCCEEDED".equals(executions.findById(executionId).orElseThrow().getStatus())) {
            Thread.sleep(25);
        }
        var execution = executions.findById(executionId).orElseThrow();
        assertThat(execution.getStatus()).isEqualTo("SUCCEEDED");
        assertThat(execution.getResult()).containsEntry("mode", "DRY_RUN");
        assertThat(attempts.findByExecutionIdAndAttemptNumber(executionId, 1).orElseThrow().getStatus())
                .isEqualTo("SUCCEEDED");
    }

    @Test
    void taskFailureRetriesThenDeadLettersAfterConfiguredLimit() {
        var executionId = createQueuedExecution();
        var first = store.claim(executionId, "failure-test", Instant.now(), 60);
        store.fail(first, "TEST_FAILURE", "first attempt failed", false);

        var retry = executions.findById(executionId).orElseThrow();
        assertThat(retry.getStatus()).isEqualTo("RETRY_WAIT");
        assertThat(attempts.findByExecutionIdAndAttemptNumber(executionId, 1).orElseThrow().getStatus())
                .isEqualTo("FAILED");
        assertThat(jobs.findById(retry.getJobId()).orElseThrow().getStatus()).isEqualTo(JobStatus.QUEUED);

        var second = store.claim(executionId, "failure-test", Instant.now().plusSeconds(1), 60);
        store.fail(second, "TEST_FAILURE", "second attempt failed", false);
        assertThat(executions.findById(executionId).orElseThrow().getStatus()).isEqualTo("DEAD_LETTERED");
        assertThat(attempts.findByExecutionIdAndAttemptNumber(executionId, 2).orElseThrow().getStatus())
                .isEqualTo("FAILED");
        assertThat(jobs.findById(retry.getJobId()).orElseThrow().getStatus()).isEqualTo(JobStatus.FAILED);
    }

    @Test
    void expiredLeasesAreRecoveredAndEventuallyDeadLettered() {
        var executionId = createQueuedExecution();
        var first = store.claim(executionId, "lease-test", Instant.now(), 60);
        var expiredAt = Instant.now().minusSeconds(5);
        jdbc.update("update job_executions set lease_expires_at = ? where id = ?", Timestamp.from(expiredAt), executionId);

        assertThat(store.recoverExpiredLeases(Instant.now())).isEqualTo(1);
        assertThat(executions.findById(executionId).orElseThrow().getStatus()).isEqualTo("RETRY_WAIT");
        assertThat(attempts.findByExecutionIdAndAttemptNumber(executionId, first.attempt()).orElseThrow().getErrorCode())
                .isEqualTo("WORKER_LOST");

        var second = store.claim(executionId, "lease-test", Instant.now().plusSeconds(1), 60);
        jdbc.update("update job_executions set lease_expires_at = ? where id = ?",
                Timestamp.from(Instant.now().minusSeconds(5)), executionId);
        assertThat(store.recoverExpiredLeases(Instant.now())).isEqualTo(1);
        assertThat(executions.findById(executionId).orElseThrow().getStatus()).isEqualTo("DEAD_LETTERED");
        assertThat(attempts.findByExecutionIdAndAttemptNumber(executionId, second.attempt()).orElseThrow().getErrorCode())
                .isEqualTo("WORKER_LOST");
    }

    private ClaimedExecution claimAfter(CountDownLatch start, UUID executionId) {
        try {
            start.await();
            return store.claim(executionId, "test-worker-" + Thread.currentThread().threadId(), Instant.now(), 60);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }

    private UUID createQueuedExecution() {
        var owner = users.save(new UserEntity(UUID.randomUUID(), "Worker Test", "worker-" + UUID.randomUUID()
                + "@example.com", "unused-test-hash", UserRole.OPERATOR));
        var target = Map.<String, Object>of("kind", "TASK", "taskType", "report.generate", "payload", Map.of("format", "pdf"));
        var job = jobs.save(new JobEntity(UUID.randomUUID(), owner.getId(), "Worker test", null, "report.generate",
                target, JobStatus.QUEUED, JobPriority.MEDIUM, 30, 1, 0, null, null));
        var execution = executions.save(new JobExecutionEntity(UUID.randomUUID(), job.getId(), null,
                "worker-test:" + UUID.randomUUID(), Instant.now(), "QUEUED", Instant.now()));
        return execution.getId();
    }
}
