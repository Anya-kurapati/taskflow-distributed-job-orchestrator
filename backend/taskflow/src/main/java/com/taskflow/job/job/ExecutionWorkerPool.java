package com.taskflow.job.job;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Polls durable work and executes it on a bounded local pool. Database claims coordinate JVMs. */
@Component
@ConditionalOnProperty(name = "taskflow.worker.enabled", havingValue = "true", matchIfMissing = true)
public class ExecutionWorkerPool {
    private static final Logger log = LoggerFactory.getLogger(ExecutionWorkerPool.class);
    private final JobExecutionRepository executions;
    private final ExecutionStore store;
    private final List<TaskHandler> handlers;
    private final String workerId = UUID.randomUUID().toString();
    private final AtomicInteger activeWorkers = new AtomicInteger();
    private final ConcurrentHashMap<UUID, FutureTask<Void>> inFlight = new ConcurrentHashMap<>();
    private final ExecutionCancellationRegistry cancellations;
    private final Semaphore webhookPermits;
    private final java.util.concurrent.locks.ReentrantLock dispatchLock = new java.util.concurrent.locks.ReentrantLock();
    private volatile boolean accepting = true;
    private final ThreadPoolExecutor pool;
    private final ScheduledExecutorService watchdog;
    private final int leaseSeconds;
    private final Counter succeededCounter;
    private final Counter failedCounter;
    private final AtomicLong nextPollFailureLogAt = new AtomicLong();

    public ExecutionWorkerPool(JobExecutionRepository executions, ExecutionStore store, List<TaskHandler> handlers,
            @Value("${taskflow.worker.concurrency:4}") int concurrency,
            @Value("${taskflow.worker.queue-capacity:32}") int queueCapacity,
            @Value("${taskflow.worker.webhook-concurrency:2}") int webhookConcurrency,
            @Value("${taskflow.worker.lease-seconds:60}") int leaseSeconds,
            ExecutionCancellationRegistry cancellations, MeterRegistry meters) {
        if (concurrency < 1 || queueCapacity < 1 || webhookConcurrency < 1 || leaseSeconds < 1)
            throw new IllegalArgumentException("Worker limits must be positive");
        this.executions = executions;
        this.store = store;
        this.handlers = List.copyOf(handlers);
        this.leaseSeconds = leaseSeconds;
        this.cancellations = cancellations;
        this.webhookPermits = new Semaphore(webhookConcurrency);
        ThreadFactory workerFactory = Thread.ofPlatform().name("taskflow-worker-", 0).factory();
        this.pool = new ThreadPoolExecutor(concurrency, concurrency, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queueCapacity), workerFactory, new ThreadPoolExecutor.AbortPolicy());
        this.watchdog = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().name("taskflow-watchdog-", 0).factory());
        this.succeededCounter = meters.counter("taskflow.worker.executions", "outcome", "succeeded");
        this.failedCounter = meters.counter("taskflow.worker.executions", "outcome", "failed");
        Gauge.builder("taskflow.worker.active", activeWorkers, AtomicInteger::get).register(meters);
        Gauge.builder("taskflow.worker.queue.size", pool, executor -> executor.getQueue().size()).register(meters);
        Gauge.builder("taskflow.worker.in_flight", inFlight, Map::size).register(meters);
        Gauge.builder("taskflow.worker.webhook.available_permits", webhookPermits, Semaphore::availablePermits).register(meters);
    }

    @Scheduled(fixedDelayString = "${taskflow.worker.poll-delay-ms:500}")
    public void poll() {
        try { dispatchAvailable(); }
        catch (RuntimeException exception) {
            var now = System.currentTimeMillis();
            var next = nextPollFailureLogAt.get();
            if (now >= next && nextPollFailureLogAt.compareAndSet(next, now + 30_000))
                log.error("Worker poll failed; retrying after the configured poll delay ({})", exception.getClass().getSimpleName());
        }
    }

    @Scheduled(fixedDelayString = "${taskflow.worker.heartbeat-delay-ms:10000}")
    public void heartbeat() {
        var now = Instant.now();
        inFlight.keySet().forEach(id -> executions.heartbeat(id, workerId, now, now.plusSeconds(leaseSeconds)));
    }

    public int dispatchAvailable() {
        if (!accepting || !dispatchLock.tryLock()) return 0;
        try {
        store.recoverExpiredLeases(Instant.now());
        // The executor can accept running tasks plus its bounded waiting queue.
        int freeSlots = pool.getMaximumPoolSize() - pool.getActiveCount() + pool.getQueue().remainingCapacity();
        if (freeSlots <= 0) return 0;
        var ids = executions.findDueIds(Instant.now(), PageRequest.of(0, freeSlots));
        var dispatched = 0;
        for (var id : ids) {
            var claimed = store.claim(id, workerId, Instant.now(), leaseSeconds);
            if (claimed == null) continue;
            if (submit(claimed)) dispatched++;
        }
        return dispatched;
        } finally {
            dispatchLock.unlock();
        }
    }

    private boolean submit(ClaimedExecution claimed) {
        var result = new CompletableFuture<Map<String, Object>>();
        var future = new FutureTask<Void>(() -> {
            activeWorkers.incrementAndGet();
            try {
                var handler = handlers.stream().filter(candidate -> candidate.supports(claimed.type())).findFirst()
                        .orElseThrow(() -> new IllegalStateException("No handler is registered for this task type"));
                boolean webhook = "http.webhook".equals(claimed.type());
                if (webhook && !webhookPermits.tryAcquire(claimed.timeoutSeconds(), TimeUnit.SECONDS))
                    throw new TaskExecutionException("WEBHOOK_CAPACITY", "Webhook concurrency limit was reached");
                try {
                    result.complete(handler.execute(claimed.target(), java.time.Duration.ofSeconds(claimed.timeoutSeconds())));
                } finally {
                    if (webhook) webhookPermits.release();
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                result.completeExceptionally(exception);
            } catch (Exception exception) {
                result.completeExceptionally(exception);
            } finally {
                activeWorkers.decrementAndGet();
            }
            return null;
        }) {
            @Override public void run() {
                if (isCancelled()) return;
                var scheduledTimeout = watchdog.schedule(() -> {
                    if (!isDone()) {
                        result.completeExceptionally(new TimeoutException("Execution exceeded its configured time limit"));
                        cancel(true);
                    }
                }, claimed.timeoutSeconds(), TimeUnit.SECONDS);
                try {
                    super.run();
                } finally {
                    scheduledTimeout.cancel(false);
                }
            }

            @Override protected void done() {
                if (isCancelled()) result.completeExceptionally(new java.util.concurrent.CancellationException("Execution was cancelled"));
            }
        };
        inFlight.put(claimed.executionId(), future);
        cancellations.register(claimed.executionId(), future);
        result.whenComplete((value, failure) -> {
            inFlight.remove(claimed.executionId(), future);
            cancellations.remove(claimed.executionId(), future);
            if (failure == null) {
                store.succeed(claimed, value == null ? Map.of() : value);
                succeededCounter.increment();
                log.info("Execution completed: executionId={} jobId={} attempt={}", claimed.executionId(), claimed.jobId(), claimed.attempt());
            } else {
                var cause = failure instanceof java.util.concurrent.CompletionException && failure.getCause() != null
                        ? failure.getCause() : failure;
                boolean timedOut = cause instanceof TimeoutException;
                var code = timedOut ? "EXECUTION_TIMED_OUT"
                        : cause instanceof TaskExecutionException taskFailure ? taskFailure.code() : "TASK_FAILED";
                store.fail(claimed, code, safeMessage(cause), timedOut);
                failedCounter.increment();
                log.warn("Execution failed: executionId={} jobId={} attempt={} code={}", claimed.executionId(), claimed.jobId(), claimed.attempt(), code);
            }
        });
        try {
            pool.execute(future);
        } catch (java.util.concurrent.RejectedExecutionException rejected) {
            inFlight.remove(claimed.executionId(), future);
            cancellations.remove(claimed.executionId(), future);
            store.fail(claimed, "WORKER_CAPACITY", "Worker capacity was reached", false);
            return false;
        }
        return true;
    }

    private static String safeMessage(Throwable failure) {
        var message = failure.getMessage();
        return message == null || message.isBlank() ? failure.getClass().getSimpleName() : message;
    }

    public int activeWorkers() { return activeWorkers.get(); }
    public int queuedWorkers() { return pool.getQueue().size(); }
    public int inFlightCount() { return inFlight.size(); }

    @PreDestroy
    public void shutdown() {
        accepting = false;
        dispatchLock.lock();
        try {
            pool.shutdown();
        } finally {
            dispatchLock.unlock();
        }
        try {
            if (!pool.awaitTermination(10, TimeUnit.SECONDS)) pool.shutdownNow();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            pool.shutdownNow();
        }
        watchdog.shutdownNow();
    }
}
