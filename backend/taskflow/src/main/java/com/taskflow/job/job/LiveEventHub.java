package com.taskflow.job.job;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Per-instance SSE fan-out with a small reconnect buffer; reconnect also triggers a client resync. */
@Component
public class LiveEventHub {
    private static final Logger log = LoggerFactory.getLogger(LiveEventHub.class);
    private static final int HISTORY_LIMIT = 100;
    private final AtomicLong sequence = new AtomicLong();
    private final ConcurrentHashMap<UUID, Set<SseEmitter>> subscribers = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, ArrayDeque<Envelope>> history = new ConcurrentHashMap<>();

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onEvent(LiveEventPublisher.Event event) {
        var envelope = new Envelope(sequence.incrementAndGet(), event.payload());
        var buffer = history.computeIfAbsent(event.ownerId(), ignored -> new ArrayDeque<>());
        synchronized (buffer) {
            buffer.addLast(envelope);
            while (buffer.size() > HISTORY_LIMIT) buffer.removeFirst();
        }
        subscribers.getOrDefault(event.ownerId(), Set.of()).forEach(emitter -> send(emitter, envelope));
    }

    public SseEmitter subscribe(UUID ownerId, String lastEventId) {
        var emitter = new SseEmitter(30L * 60 * 1000);
        var listeners = subscribers.computeIfAbsent(ownerId, ignored -> new CopyOnWriteArraySet<>());
        listeners.add(emitter);
        Runnable remove = () -> {
            listeners.remove(emitter);
            if (listeners.isEmpty()) subscribers.remove(ownerId, listeners);
        };
        emitter.onCompletion(remove);
        emitter.onTimeout(() -> { remove.run(); emitter.complete(); });
        emitter.onError(ignored -> remove.run());
        try {
            emitter.send(SseEmitter.event().comment("connected"));
            long cursor = parseCursor(lastEventId);
            var buffer = history.get(ownerId);
            if (buffer != null) {
                synchronized (buffer) {
                    for (var envelope : buffer) if (envelope.id() > cursor) send(emitter, envelope);
                }
            }
        } catch (IOException exception) {
            remove.run();
            emitter.completeWithError(exception);
        }
        return emitter;
    }

    private void send(SseEmitter emitter, Envelope envelope) {
        try { emitter.send(SseEmitter.event().id(Long.toString(envelope.id())).data(envelope.payload())); }
        catch (IOException exception) {
            log.debug("SSE client disconnected", exception);
            emitter.completeWithError(exception);
        }
    }

    private static long parseCursor(String value) {
        if (value == null || value.isBlank()) return 0;
        try { return Long.parseLong(value); } catch (NumberFormatException ignored) { return 0; }
    }
    private record Envelope(long id, Map<String, Object> payload) { }
}
