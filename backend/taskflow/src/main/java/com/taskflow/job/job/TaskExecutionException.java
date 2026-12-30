package com.taskflow.job.job;

public class TaskExecutionException extends RuntimeException {
    private final String code;
    public TaskExecutionException(String code, String message) { super(message); this.code = code; }
    public TaskExecutionException(String code, String message, Throwable cause) { super(message, cause); this.code = code; }
    public String code() { return code; }
}
