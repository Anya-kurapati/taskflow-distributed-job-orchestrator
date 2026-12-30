package com.taskflow.job.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import com.taskflow.job.security.RefreshTokenRepository;
import com.taskflow.job.user.UserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.context.support.DirtiesContextTestExecutionListener;
import org.springframework.test.context.web.ServletTestExecutionListener;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestExecutionListeners(listeners = {
        ServletTestExecutionListener.class,
        DependencyInjectionTestExecutionListener.class,
        DirtiesContextTestExecutionListener.class
}, mergeMode = TestExecutionListeners.MergeMode.REPLACE_DEFAULTS)
class JobApiIntegrationTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JobRepository jobs;
    @Autowired private RefreshTokenRepository refreshTokens;
    @Autowired private UserRepository users;

    @BeforeEach
    void clearData() {
        jobs.deleteAllInBatch();
        refreshTokens.deleteAllInBatch();
        users.deleteAllInBatch();
    }

    @Test
    void operatorCanCreateAndListAnOwnedJob() throws Exception {
        var operator = register("job-owner@example.com");
        var payload = """
                {
                  "name":"Nightly report",
                  "description":"Generate the monthly summary",
                  "priority":"HIGH",
                  "target":{"kind":"TASK","taskType":"report.generate","payload":{"month":"2026-11","format":"pdf"}},
                  "timeoutSeconds":300,
                  "maxRetries":2,
                  "retryDelaySeconds":45
                }
                """;

        var created = mockMvc.perform(post("/api/v1/jobs")
                        .cookie(operator.csrfCookie())
                        .header("X-XSRF-TOKEN", operator.csrfToken())
                        .header("Authorization", "Bearer " + operator.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn();
        var job = objectMapper.readTree(created.getResponse().getContentAsString());
        var jobId = job.path("id").asText();
        assertThat(job.path("type").asText()).isEqualTo("report.generate");
        assertThat(job.path("status").asText()).isEqualTo("QUEUED");
        assertThat(job.path("target").path("payload").path("month").asText()).isEqualTo("2026-11");

        var page = mockMvc.perform(get("/api/v1/jobs")
                        .param("page", "1")
                        .param("pageSize", "10")
                        .param("search", "nightly")
                        .header("Authorization", "Bearer " + operator.accessToken()))
                .andExpect(status().isOk())
                .andReturn();
        var body = objectMapper.readTree(page.getResponse().getContentAsString());
        assertThat(body.path("page").asInt()).isEqualTo(1);
        assertThat(body.path("totalItems").asInt()).isEqualTo(1);
        assertThat(body.path("items").get(0).path("id").asText()).isEqualTo(jobId);

        var summaryResponse = mockMvc.perform(get("/api/v1/dashboard/summary")
                        .header("Authorization", "Bearer " + operator.accessToken()))
                .andExpect(status().isOk())
                .andReturn();
        var summary = objectMapper.readTree(summaryResponse.getResponse().getContentAsString());
        assertThat(summary.path("totalJobs").asLong()).isEqualTo(1);
        assertThat(summary.path("pendingJobs").asLong()).isEqualTo(1);

        var persistedJob = jobs.findById(UUID.fromString(jobId)).orElseThrow();
        persistedJob.setStartedAt(Instant.now());
        jobs.saveAndFlush(persistedJob);
        var recentResponse = mockMvc.perform(get("/api/v1/dashboard/recent-executions")
                        .param("limit", "10")
                        .header("Authorization", "Bearer " + operator.accessToken()))
                .andExpect(status().isOk())
                .andReturn();
        var recent = objectMapper.readTree(recentResponse.getResponse().getContentAsString());
        assertThat(recent.get(0).path("id").asText()).isEqualTo(jobId);

        var history = mockMvc.perform(get("/api/v1/jobs/{id}/executions", jobId)
                        .header("Authorization", "Bearer " + operator.accessToken()))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(objectMapper.readTree(history.getResponse().getContentAsString()).isArray()).isTrue();
    }

    @Test
    void jobOwnershipIsEnforcedAndUnregisteredTaskTypesAreRejected() throws Exception {
        var owner = register("owner@example.com");
        var other = register("other@example.com");
        var create = mockMvc.perform(post("/api/v1/jobs")
                        .cookie(owner.csrfCookie())
                        .header("X-XSRF-TOKEN", owner.csrfToken())
                        .header("Authorization", "Bearer " + owner.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Private job","priority":"LOW","target":{"kind":"TASK","taskType":"report.generate","payload":{}},"timeoutSeconds":60,"maxRetries":0,"retryDelaySeconds":0}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        var id = objectMapper.readTree(create.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(get("/api/v1/jobs/{id}", id)
                        .header("Authorization", "Bearer " + other.accessToken()))
                .andExpect(status().isNotFound());

        var invalid = mockMvc.perform(post("/api/v1/jobs")
                        .cookie(other.csrfCookie())
                        .header("X-XSRF-TOKEN", other.csrfToken())
                        .header("Authorization", "Bearer " + other.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bad task","priority":"LOW","target":{"kind":"TASK","taskType":"shell.exec","payload":{}},"timeoutSeconds":60,"maxRetries":0,"retryDelaySeconds":0}
                                """))
                .andExpect(status().isBadRequest())
                .andReturn();
        assertThat(objectMapper.readTree(invalid.getResponse().getContentAsString()).path("code").asText())
                .isEqualTo("UNKNOWN_TASK_TYPE");
    }

    @Test
    void dashboardTrendsAreGroupedInTheDatabaseAndScopedToTheOwner() throws Exception {
        var operator = register("trend-owner@example.com");
        var ownerId = users.findByEmail("trend-owner@example.com").orElseThrow().getId();
        var bucket = Instant.now().truncatedTo(ChronoUnit.HOURS);
        jobs.save(new JobEntity(UUID.randomUUID(), ownerId, "Completed trend", null, "report.generate",
                Map.of("kind", "TASK", "taskType", "report.generate", "payload", Map.of()),
                JobStatus.COMPLETED, JobPriority.LOW, 60, 0, 0, null, null));
        jobs.save(new JobEntity(UUID.randomUUID(), ownerId, "Failed trend", null, "report.generate",
                Map.of("kind", "TASK", "taskType", "report.generate", "payload", Map.of()),
                JobStatus.FAILED, JobPriority.LOW, 60, 0, 0, null, null));
        var completed = jobs.findAll().stream().filter(job -> job.getName().equals("Completed trend")).findFirst().orElseThrow();
        completed.setCompletedAt(bucket.plus(5, ChronoUnit.MINUTES));
        jobs.save(completed);
        var failed = jobs.findAll().stream().filter(job -> job.getName().equals("Failed trend")).findFirst().orElseThrow();
        failed.setCompletedAt(bucket.plus(10, ChronoUnit.MINUTES));
        jobs.saveAndFlush(failed);

        var response = mockMvc.perform(get("/api/v1/dashboard/trends")
                        .param("range", "24h")
                        .header("Authorization", "Bearer " + operator.accessToken()))
                .andExpect(status().isOk())
                .andReturn();
        var points = objectMapper.readTree(response.getResponse().getContentAsString()).path("points");
        var matchingBucket = bucket.toString();
        var point = java.util.stream.StreamSupport.stream(points.spliterator(), false)
                .filter(item -> item.path("timestamp").asText().equals(matchingBucket)).findFirst().orElseThrow();
        assertThat(point.path("completed").asLong()).isEqualTo(1);
        assertThat(point.path("failed").asLong()).isEqualTo(1);

        var dailyResponse = mockMvc.perform(get("/api/v1/dashboard/trends")
                        .param("range", "7d")
                        .header("Authorization", "Bearer " + operator.accessToken()))
                .andExpect(status().isOk())
                .andReturn();
        var dailyPoints = objectMapper.readTree(dailyResponse.getResponse().getContentAsString()).path("points");
        var dailyBucket = bucket.truncatedTo(ChronoUnit.DAYS).toString();
        var dailyPoint = java.util.stream.StreamSupport.stream(dailyPoints.spliterator(), false)
                .filter(item -> item.path("timestamp").asText().equals(dailyBucket)).findFirst().orElseThrow();
        assertThat(dailyPoint.path("completed").asLong()).isEqualTo(1);
        assertThat(dailyPoint.path("failed").asLong()).isEqualTo(1);
    }

    private AuthSession register(String email) throws Exception {
        var csrfResponse = mockMvc.perform(get("/api/v1/auth/csrf")).andExpect(status().isOk()).andReturn();
        var csrfBody = objectMapper.readTree(csrfResponse.getResponse().getContentAsString());
        var csrfCookie = csrfResponse.getResponse().getCookie("XSRF-TOKEN");
        var csrfToken = csrfBody.path("token").asText();
        var response = mockMvc.perform(post("/api/v1/auth/register")
                        .cookie(csrfCookie)
                        .header("X-XSRF-TOKEN", csrfToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new Registration("Job Owner", email, "a-long-password-123"))))
                .andExpect(status().isCreated())
                .andReturn();
        return new AuthSession(objectMapper.readTree(response.getResponse().getContentAsString()).path("accessToken").asText(),
                csrfToken, csrfCookie);
    }

    private record Registration(String name, String email, String password) { }
    private record AuthSession(String accessToken, String csrfToken, Cookie csrfCookie) { }
}
