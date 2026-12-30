package com.taskflow.job.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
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

@SpringBootTest
@ActiveProfiles("test")
@TestExecutionListeners(listeners = { DependencyInjectionTestExecutionListener.class,
        DirtiesContextTestExecutionListener.class }, mergeMode = TestExecutionListeners.MergeMode.REPLACE_DEFAULTS)
class ScheduleServiceIntegrationTests {
    @Autowired private UserRepository users;
    @Autowired private JobRepository jobs;
    @Autowired private JobExecutionRepository executions;
    @Autowired private JobScheduleRepository schedules;
    @Autowired private ScheduleService service;

    @BeforeEach
    void clearData() { jobs.deleteAllInBatch(); schedules.deleteAllInBatch(); users.deleteAllInBatch(); }

    @Test
    void oneTimeScheduleCreatesOneDurableJobAndOccurrence() {
        var owner = createUser();
        var runAt = Instant.now().plusSeconds(10);
        var created = service.create(owner, request(new ScheduleRequest.Trigger("ONCE", runAt, null, null)));
        assertThat(created.status()).isEqualTo("ACTIVE");

        assertThat(service.dispatchDue(runAt.plusSeconds(1), 100)).isEqualTo(1);
        var completed = schedules.findById(UUID.fromString(created.id())).orElseThrow();
        assertThat(completed.getStatus()).isEqualTo("COMPLETED");
        assertThat(completed.getLastRunOutcome()).isEqualTo("CREATED");
        assertThat(jobs.findAll()).hasSize(1);
        assertThat(executions.findAll()).hasSize(1);
        assertThat(service.dispatchDue(runAt.plusSeconds(2), 100)).isZero();
    }

    @Test
    void cronScheduleCalculatesNextOccurrenceInItsTimezone() {
        var created = service.create(createUser(), request(new ScheduleRequest.Trigger("CRON", null,
                "*/5 * * * *", "Asia/Kolkata")));
        assertThat(created.trigger()).containsEntry("timezone", "Asia/Kolkata");
        assertThat(created.nextRunAt()).isAfter(Instant.now());
    }

    private UUID createUser() {
        return users.save(new UserEntity(UUID.randomUUID(), "Schedule Test", "schedule-" + UUID.randomUUID()
                + "@example.com", "unused-test-hash", UserRole.OPERATOR)).getId();
    }

    private static ScheduleRequest request(ScheduleRequest.Trigger trigger) {
        return new ScheduleRequest("Scheduled report", null, trigger, "SKIP",
                new ScheduleRequest.JobTemplate(JobPriority.MEDIUM,
                        Map.of("kind", "TASK", "taskType", "report.generate", "payload", Map.of("report", "daily")),
                        60, 1, 5));
    }
}
