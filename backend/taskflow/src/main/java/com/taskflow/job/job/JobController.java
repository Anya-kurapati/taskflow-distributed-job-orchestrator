package com.taskflow.job.job;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/jobs")
public class JobController {

    private final JobService jobService;

    public JobController(JobService jobService) {
        this.jobService = jobService;
    }

    @GetMapping
    public PageResponse<JobResponse> list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) JobStatus status,
            @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "createdAt:desc") String sort) {
        return jobService.list(userId(jwt), isAdministrator(jwt), search, status, type, sort, page, pageSize);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public JobResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateJobRequest request) {
        return jobService.create(userId(jwt), request);
    }

    @GetMapping("/{id}")
    public JobResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return jobService.get(id, userId(jwt), isAdministrator(jwt));
    }

    @GetMapping("/{id}/executions")
    public List<JobExecutionResponse> executions(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return jobService.executions(id, userId(jwt), isAdministrator(jwt));
    }

    @PostMapping("/{id}/retry")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public JobResponse retry(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return jobService.action(id, userId(jwt), isAdministrator(jwt), "retry");
    }

    @PostMapping("/{id}/pause")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public JobResponse pause(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return jobService.action(id, userId(jwt), isAdministrator(jwt), "pause");
    }

    @PostMapping("/{id}/resume")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public JobResponse resume(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return jobService.action(id, userId(jwt), isAdministrator(jwt), "resume");
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public JobResponse cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return jobService.action(id, userId(jwt), isAdministrator(jwt), "cancel");
    }

    private static UUID userId(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }

    private static boolean isAdministrator(Jwt jwt) {
        var roles = jwt.getClaimAsStringList("roles");
        return roles != null && roles.contains("ADMIN");
    }
}
