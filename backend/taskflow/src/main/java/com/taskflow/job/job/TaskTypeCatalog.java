package com.taskflow.job.job;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

@Component
public class TaskTypeCatalog {

    private final List<TaskTypeResponse> taskTypes = List.of(
            new TaskTypeResponse("email.send", "Send email", "Validate and enqueue an email notification payload (delivery adapter not configured).",
                    Map.of("template", "welcome", "recipients", List.of("user@example.com"), "locale", "en")),
            new TaskTypeResponse("report.generate", "Generate report", "Validate a report request for execution by a registered report handler.",
                    Map.of("report", "monthly-usage", "month", "2026-11", "format", "pdf")),
            new TaskTypeResponse("image.resize", "Resize images", "Validate an image-processing request for an installed storage adapter.",
                    Map.of("bucket", "product-images", "prefix", "new/", "sizes", List.of(256, 512, 1024))),
            new TaskTypeResponse("data.sync", "Sync data", "Validate a synchronization request between registered systems.",
                    Map.of("source", "crm", "destination", "warehouse", "entity", "contacts")),
            new TaskTypeResponse("billing.invoice", "Issue invoices", "Validate an invoice generation request for a configured billing adapter.",
                    Map.of("period", "2026-11", "dryRun", true)),
            new TaskTypeResponse("cache.warm", "Warm cache", "Validate a cache-warming request for a configured cache adapter.",
                    Map.of("index", "products", "topQueries", 500)));

    public List<TaskTypeResponse> all() { return taskTypes; }

    public boolean contains(String type) {
        return taskTypes.stream().anyMatch(task -> task.type().equals(type));
    }

    public record TaskTypeResponse(String type, String name, String description, Map<String, Object> examplePayload) {
    }
}
