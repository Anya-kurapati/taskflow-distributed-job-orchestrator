package com.taskflow.job.job;

import java.util.Map;
import java.time.Duration;

/** A registered, allow-listed task implementation. Handlers must honor interruption. */
public interface TaskHandler {
    boolean supports(String type);
    Map<String, Object> execute(Map<String, Object> target, Duration timeout) throws Exception;
}
