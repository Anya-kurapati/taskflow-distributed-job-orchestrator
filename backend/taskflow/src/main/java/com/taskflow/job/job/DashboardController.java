package com.taskflow.job.job;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {
    private final DashboardService service;
    public DashboardController(DashboardService service) { this.service = service; }
    @GetMapping("/summary")
    public Map<String, Object> summary(@AuthenticationPrincipal Jwt jwt) { return service.summary(userId(jwt), isAdmin(jwt)); }
    @GetMapping("/trends")
    public Map<String, Object> trends(@AuthenticationPrincipal Jwt jwt, @RequestParam String range) {
        return service.trends(userId(jwt), isAdmin(jwt), range);
    }
    @GetMapping("/recent-executions")
    public List<JobResponse> recent(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "10") int limit) {
        return service.recent(userId(jwt), isAdmin(jwt), limit);
    }
    private static UUID userId(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }
    private static boolean isAdmin(Jwt jwt) { var roles = jwt.getClaimAsStringList("roles"); return roles != null && roles.contains("ADMIN"); }
}
