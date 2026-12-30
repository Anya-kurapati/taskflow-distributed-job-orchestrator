package com.taskflow.job.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import com.taskflow.job.user.UserEntity;
import com.taskflow.job.user.UserRepository;
import com.taskflow.job.user.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.context.support.DirtiesContextTestExecutionListener;

@SpringBootTest(properties = {
        "taskflow.worker.enabled=true",
        "taskflow.worker.concurrency=1",
        "taskflow.worker.queue-capacity=1",
        "taskflow.worker.poll-delay-ms=60000",
        "taskflow.worker.heartbeat-delay-ms=1000"
})
@ActiveProfiles("test")
@Import(ExecutionWorkerQueueIntegrationTests.HandlerConfiguration.class)
@TestExecutionListeners(listeners = { DependencyInjectionTestExecutionListener.class,
        DirtiesContextTestExecutionListener.class }, mergeMode = TestExecutionListeners.MergeMode.REPLACE_DEFAULTS)
class ExecutionWorkerQueueIntegrationTests {
    @Autowired private UserRepository users;
    @Autowired private JobRepository jobs;
    @Autowired private JobExecutionRepository executions;
    @Autowired private ExecutionWorkerPool pool;
    @Autowired private GateTaskHandler handler;

    @BeforeEach
    void clearData() {
        jobs.deleteAllInBatch();
        users.deleteAllInBatch();
        handler.reset();
    }

    @Test
    @Timeout(value = 45, unit = TimeUnit.SECONDS)
    void fillsOnlyConfiguredQueueAndStartsTimeoutWhenTaskBegins() throws Exception {
        var blockingExecution = createExecution("blocking", 10, true);
        var shortExecution = createExecution("short-timeout", 1, false);
        var waitingExecution = createExecution("waiting", 10, false);

        assertThat(pool.dispatchAvailable()).isEqualTo(2);
        assertThat(handler.awaitStarted()).isTrue();
        assertThat(pool.activeWorkers()).isEqualTo(1);
        assertThat(pool.queuedWorkers()).isEqualTo(1);
        assertThat(pool.inFlightCount()).isEqualTo(2);
        assertThat(pool.dispatchAvailable()).isZero();
        assertThat(executions.findById(waitingExecution).orElseThrow().getStatus()).isEqualTo("QUEUED");

        // The short execution waits in the queue longer than its execution timeout.
        Thread.sleep(1_200);
        assertThat(executions.findById(shortExecution).orElseThrow().getStatus()).isEqualTo("RUNNING");

        handler.release();
        awaitStatus(blockingExecution, "SUCCEEDED");
        awaitStatus(shortExecution, "SUCCEEDED");

        assertThat(pool.dispatchAvailable()).isEqualTo(1);
        awaitStatus(waitingExecution, "SUCCEEDED");
    }

    private UUID createExecution(String name, int timeoutSeconds, boolean hold) {
        var owner = users.save(new UserEntity(UUID.randomUUID(), "Queue Test", "queue-" + UUID.randomUUID()
                + "@example.com", "unused-test-hash", UserRole.OPERATOR));
        var target = Map.<String, Object>of("kind", "TASK", "taskType", "worker.queue-test", "payload", Map.of(),
                "hold", hold);
        var job = jobs.saveAndFlush(new JobEntity(UUID.randomUUID(), owner.getId(), name, null, "worker.queue-test",
                target, JobStatus.QUEUED, JobPriority.MEDIUM, timeoutSeconds, 0, 0, null, null));
        var execution = executions.saveAndFlush(new JobExecutionEntity(UUID.randomUUID(), job.getId(), null,
                "queue-test:" + UUID.randomUUID(), Instant.now().minusMillis(50), "QUEUED", Instant.now()));
        return execution.getId();
    }

    private void awaitStatus(UUID executionId, String expected) throws InterruptedException {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline
                && !expected.equals(executions.findById(executionId).orElseThrow().getStatus())) {
            Thread.sleep(25);
        }
        assertThat(executions.findById(executionId).orElseThrow().getStatus()).isEqualTo(expected);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class HandlerConfiguration {
        @Bean GateTaskHandler gateTaskHandler() { return new GateTaskHandler(); }
    }

    static class GateTaskHandler implements TaskHandler {
        private volatile CountDownLatch started = new CountDownLatch(1);
        private volatile CountDownLatch release = new CountDownLatch(1);

        void reset() {
            started = new CountDownLatch(1);
            release = new CountDownLatch(1);
        }

        boolean awaitStarted() throws InterruptedException { return started.await(5, TimeUnit.SECONDS); }
        void release() { release.countDown(); }

        @Override public boolean supports(String type) { return "worker.queue-test".equals(type); }

        @Override
        public Map<String, Object> execute(Map<String, Object> target, Duration timeout) throws Exception {
            if (Boolean.TRUE.equals(target.get("hold"))) {
                started.countDown();
                if (!release.await(timeout.toMillis(), TimeUnit.MILLISECONDS))
                    throw new TaskExecutionException("TEST_GATE_TIMEOUT", "Test task gate timed out");
            }
            return Map.of("completed", true);
        }
    }
}
