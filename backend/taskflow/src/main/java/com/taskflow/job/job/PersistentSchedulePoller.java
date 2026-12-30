package com.taskflow.job.job;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "taskflow.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class PersistentSchedulePoller {
    private static final Logger log = LoggerFactory.getLogger(PersistentSchedulePoller.class);
    private final ScheduleService schedules;
    public PersistentSchedulePoller(ScheduleService schedules) { this.schedules = schedules; }

    @Scheduled(fixedDelayString = "${taskflow.scheduler.poll-delay-ms:1000}")
    public void poll() {
        try { schedules.dispatchDue(Instant.now(), 100); }
        catch (RuntimeException exception) { log.error("Persistent schedule poll failed", exception); }
    }
}
