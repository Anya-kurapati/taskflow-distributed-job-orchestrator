package com.taskflow.job.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

class ExecutionWorkerLifecycleTests {

    @Test
    void executionTimeoutIsPersistedAndInterruptsCooperativeHandler() throws Exception {
        var executions = mock(JobExecutionRepository.class);
        var store = mock(ExecutionStore.class);
        var executionId = UUID.randomUUID();
        var claimed = new ClaimedExecution(executionId, UUID.randomUUID(), "blocking.test", Map.of(), 1, 1, 0, 0);
        var handlerStarted = new CountDownLatch(1);
        var handlerInterrupted = new CountDownLatch(1);
        var handlerFinished = new CountDownLatch(1);
        var failurePersisted = new CountDownLatch(1);
        when(executions.findDueIds(any(Instant.class), any())).thenReturn(List.of(executionId));
        when(store.claim(eq(executionId), anyString(), any(Instant.class), eq(60))).thenReturn(claimed);
        when(store.recoverExpiredLeases(any(Instant.class))).thenReturn(0);
        doAnswer(invocation -> {
            failurePersisted.countDown();
            return null;
        }).when(store).fail(any(ClaimedExecution.class), anyString(), anyString(), anyBoolean());

        TaskHandler handler = new TaskHandler() {
            @Override public boolean supports(String type) { return "blocking.test".equals(type); }
            @Override public Map<String, Object> execute(Map<String, Object> target, Duration timeout)
                    throws InterruptedException {
                handlerStarted.countDown();
                try {
                    new CountDownLatch(1).await();
                    return Map.of();
                } catch (InterruptedException interrupted) {
                    handlerInterrupted.countDown();
                    throw interrupted;
                } finally {
                    handlerFinished.countDown();
                }
            }
        };
        var pool = new ExecutionWorkerPool(executions, store, List.of(handler), 1, 1, 1, 60,
                new ExecutionCancellationRegistry(), new SimpleMeterRegistry());

        try {
            assertThat(pool.dispatchAvailable()).isEqualTo(1);
            assertThat(handlerStarted.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(failurePersisted.await(4, TimeUnit.SECONDS)).isTrue();
            assertThat(handlerInterrupted.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(handlerFinished.await(2, TimeUnit.SECONDS)).isTrue();
            verify(store).fail(eq(claimed), eq("EXECUTION_TIMED_OUT"), anyString(), eq(true));
            verify(store, never()).succeed(eq(claimed), any());
            assertThat(pool.inFlightCount()).isZero();
        } finally {
            pool.shutdown();
        }
    }

    @Test
    void shutdownWaitsForRunningWorkAndDrainsAcceptedQueue() throws Exception {
        var executions = mock(JobExecutionRepository.class);
        var store = mock(ExecutionStore.class);
        var firstId = UUID.randomUUID();
        var secondId = UUID.randomUUID();
        var first = claimed(firstId);
        var second = claimed(secondId);
        when(executions.findDueIds(any(Instant.class), any())).thenReturn(List.of(firstId, secondId));
        when(store.claim(eq(firstId), anyString(), any(Instant.class), eq(60))).thenReturn(first);
        when(store.claim(eq(secondId), anyString(), any(Instant.class), eq(60))).thenReturn(second);
        when(store.recoverExpiredLeases(any(Instant.class))).thenReturn(0);

        var handlerStarted = new CountDownLatch(1);
        var releaseHandler = new CountDownLatch(1);
        var completedHandlers = new AtomicInteger();
        TaskHandler handler = new TaskHandler() {
            @Override public boolean supports(String type) { return "blocking.test".equals(type); }
            @Override public Map<String, Object> execute(Map<String, Object> target, Duration timeout)
                    throws InterruptedException {
                handlerStarted.countDown();
                releaseHandler.await();
                completedHandlers.incrementAndGet();
                return Map.of("finished", true);
            }
        };
        var pool = new ExecutionWorkerPool(executions, store, List.of(handler), 1, 1, 1, 60,
                new ExecutionCancellationRegistry(), new SimpleMeterRegistry());
        var shutdownReturned = false;

        try (var releaser = Executors.newSingleThreadScheduledExecutor()) {
            assertThat(pool.dispatchAvailable()).isEqualTo(2);
            assertThat(handlerStarted.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(pool.queuedWorkers()).isEqualTo(1);

            releaser.schedule(releaseHandler::countDown, 200, TimeUnit.MILLISECONDS);
            pool.shutdown();
            shutdownReturned = true;

            assertThat(completedHandlers.get()).isEqualTo(2);
            verify(store).succeed(first, Map.of("finished", true));
            verify(store).succeed(second, Map.of("finished", true));
            assertThat(pool.activeWorkers()).isZero();
            assertThat(pool.queuedWorkers()).isZero();
            assertThat(pool.inFlightCount()).isZero();
        } finally {
            releaseHandler.countDown();
            if (!shutdownReturned) pool.shutdown();
        }
    }

    private static ClaimedExecution claimed(UUID executionId) {
        return new ClaimedExecution(executionId, UUID.randomUUID(), "blocking.test", Map.of(), 1, 30, 0, 0);
    }
}
