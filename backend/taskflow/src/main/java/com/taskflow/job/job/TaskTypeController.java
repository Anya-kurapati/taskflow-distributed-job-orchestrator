package com.taskflow.job.job;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/task-types")
public class TaskTypeController {

    private final TaskTypeCatalog catalog;

    public TaskTypeController(TaskTypeCatalog catalog) { this.catalog = catalog; }

    @GetMapping
    public List<TaskTypeCatalog.TaskTypeResponse> list() { return catalog.all(); }
}
