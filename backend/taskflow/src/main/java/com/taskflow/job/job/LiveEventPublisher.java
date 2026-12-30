package com.taskflow.job.job;

import java.util.Map;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
public class LiveEventPublisher {
    private final ApplicationEventPublisher events;
    public LiveEventPublisher(ApplicationEventPublisher events) { this.events = events; }
    public void publish(UUID ownerId, Map<String, Object> payload) { events.publishEvent(new Event(ownerId, payload)); }
    public record Event(UUID ownerId, Map<String, Object> payload) { }
}
