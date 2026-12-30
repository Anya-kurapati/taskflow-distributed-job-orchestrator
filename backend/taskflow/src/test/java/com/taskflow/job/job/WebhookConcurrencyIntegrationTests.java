package com.taskflow.job.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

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
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.context.support.DirtiesContextTestExecutionListener;

@SpringBootTest(properties = {
        "taskflow.worker.enabled=true",
        "taskflow.worker.concurrency=3",
        "taskflow.worker.queue-capacity=1",
        "taskflow.worker.webhook-concurrency=1",
        "taskflow.worker.poll-delay-ms=60000",
        "taskflow.worker.heartbeat-delay-ms=1000"
})
@ActiveProfiles("test")
@Import(WebhookConcurrencyIntegrationTests.HandlerConfiguration.class)
@TestExecutionListeners(listeners = { DependencyInjectionTestExecutionListener.class,
        DirtiesContextTestExecutionListener.class }, mergeMode = TestExecutionListeners.MergeMode.REPLACE_DEFAULTS)
class WebhookConcurrencyIntegrationTests {
    @Autowired private UserRepository users;
    @Autowired private JobRepository jobs;
    @Autowired private JobExecutionRepository executions;
    @Autowired private ExecutionWorkerPool pool;
    @Autowired private GateWebhookHandler handler;

    @BeforeEach
    void clearData() {
        jobs.deleteAllInBatch();
        users.deleteAllInBatch();
        handler.reset();
    }

    @Test
    @Timeout(value = 30, unit = TimeUnit.SECONDS)
    void semaphoreLimitsWebhookHandlersEvenWhenWorkersAreAvailable() throws Exception {
        createWebhookExecutions(3);

        assertThat(pool.dispatchAvailable()).isEqualTo(3);
        assertThat(handler.awaitFirstEntry()).isTrue();
        awaitActiveWorkers(3);
        assertThat(handler.active()).isEqualTo(1);
        assertThat(handler.maximumActive()).isEqualTo(1);

        handler.release();
        awaitTerminalExecutions(3);

        assertThat(handler.maximumActive()).isEqualTo(1);
        assertThat(executions.findAll().stream().map(JobExecutionEntity::getStatus))
                .containsOnly("SUCCEEDED");
    }

    private void createWebhookExecutions(int count) {
        var owner = users.saveAndFlush(new UserEntity(UUID.randomUUID(), "Webhook Test",
                "webhook-" + UUID.randomUUID() + "@example.com", "unused-test-hash", UserRole.OPERATOR));
        for (int index = 0; index < count; index++) {
            var target = Map.<String, Object>of("kind", "HTTP", "method", "POST",
                    "url", "https://example.com/hook", "body", Map.of("index", index));
            var job = jobs.saveAndFlush(new JobEntity(UUID.randomUUID(), owner.getId(), "Webhook " + index, null,
                    "http.webhook", target, JobStatus.QUEUED, JobPriority.MEDIUM, 10, 0, 0, null, null));
            executions.saveAndFlush(new JobExecutionEntity(UUID.randomUUID(), job.getId(), null,
                    "webhook-test:" + UUID.randomUUID(), Instant.now().minusMillis(50), "QUEUED", Instant.now()));
        }
    }

    private void awaitActiveWorkers(int expected) throws InterruptedException {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline && pool.activeWorkers() < expected) Thread.sleep(10);
        assertThat(pool.activeWorkers()).isEqualTo(expected);
    }

    private void awaitTerminalExecutions(int expected) throws InterruptedException {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline
                && executions.findAll().stream().filter(e -> "SUCCEEDED".equals(e.getStatus())).count() < expected) {
            Thread.sleep(10);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class HandlerConfiguration {
        @Bean
        @Order(Ordered.HIGHEST_PRECEDENCE)
        GateWebhookHandler gateWebhookHandler() { return new GateWebhookHandler(); }
    }

    static class GateWebhookHandler implements TaskHandler {
        private volatile CountDownLatch firstEntry = new CountDownLatch(1);
        private volatile CountDownLatch release = new CountDownLatch(1);
        private final AtomicInteger active = new AtomicInteger();
        private final AtomicInteger maximumActive = new AtomicInteger();

        void reset() {
            firstEntry = new CountDownLatch(1);
            release = new CountDownLatch(1);
            active.set(0);
            maximumActive.set(0);
        }

        boolean awaitFirstEntry() throws InterruptedException { return firstEntry.await(5, TimeUnit.SECONDS); }
        void release() { release.countDown(); }
        int active() { return active.get(); }
        int maximumActive() { return maximumActive.get(); }

        @Override public boolean supports(String type) { return "http.webhook".equals(type); }

        @Override
        public Map<String, Object> execute(Map<String, Object> target, Duration timeout) throws Exception {
            var current = active.incrementAndGet();
            maximumActive.accumulateAndGet(current, Math::max);
            firstEntry.countDown();
            try {
                if (!release.await(timeout.toMillis(), TimeUnit.MILLISECONDS))
                    throw new TaskExecutionException("TEST_GATE_TIMEOUT", "Test webhook gate timed out");
                return Map.of("accepted", true);
            } finally {
                active.decrementAndGet();
            }
        }
    }
}
