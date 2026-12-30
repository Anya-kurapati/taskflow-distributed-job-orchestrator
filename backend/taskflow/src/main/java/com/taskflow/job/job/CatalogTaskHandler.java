package com.taskflow.job.job;

import java.util.LinkedHashMap;
import java.util.Map;
import java.time.Duration;
import org.springframework.stereotype.Component;

/** Safe local adapter for catalog entries: records a dry-run, without claiming external delivery. */
@Component
public class CatalogTaskHandler implements TaskHandler {
    private final TaskTypeCatalog catalog;

    public CatalogTaskHandler(TaskTypeCatalog catalog) { this.catalog = catalog; }

    @Override public boolean supports(String type) { return catalog.contains(type); }

    @Override
    public Map<String, Object> execute(Map<String, Object> target, Duration timeout) {
        var type = String.valueOf(target.get("taskType"));
        var payload = target.get("payload");
        var result = new LinkedHashMap<String, Object>();
        result.put("mode", "DRY_RUN");
        result.put("taskType", type);
        result.put("accepted", true);
        result.put("message", "Payload was accepted by the local demo adapter; no external side effects were performed.");
        result.put("payload", payload);
        return result;
    }
}
