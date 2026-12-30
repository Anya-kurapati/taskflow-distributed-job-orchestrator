package com.taskflow.job.job;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.FutureTask;
import org.springframework.stereotype.Component;

/** Process-local best-effort interruption; persisted CANCELLED state remains authoritative. */
@Component
public class ExecutionCancellationRegistry {
    private final ConcurrentHashMap<UUID, FutureTask<Void>> running = new ConcurrentHashMap<>();
    public void register(UUID id, FutureTask<Void> future) { running.put(id, future); }
    public void remove(UUID id, FutureTask<Void> future) { running.remove(id, future); }
    public void cancel(UUID id) { var future = running.get(id); if (future != null) future.cancel(true); }
}
