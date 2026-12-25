package com.example.flowablepractice.web;

import com.example.flowablepractice.web.ApiModels.JobView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.flowable.cmmn.api.CmmnManagementService;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.engine.ManagementService;
import org.flowable.job.api.Job;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Practice async jobs, timers and failure handling (retries + dead-letter jobs) for both BPMN and CMMN.
 */
@RestController
@RequestMapping("/api/jobs")
@Tag(name = "Jobs", description = "Timers, async jobs and dead-letter jobs")
public class JobController {

    private final ManagementService managementService;
    private final CmmnManagementService cmmnManagementService;

    public JobController(ManagementService managementService, CmmnManagementService cmmnManagementService) {
        this.managementService = managementService;
        this.cmmnManagementService = cmmnManagementService;
    }

    @GetMapping("/timers")
    @Operation(summary = "Pending timer jobs (BPMN boundary/catch timers and CMMN timer event listeners)")
    public List<JobView> timers() {
        return distinct(Stream.concat(
                managementService.createTimerJobQuery().list().stream(),
                cmmnManagementService.createTimerJobQuery().list().stream()));
    }

    @PostMapping("/timers/{jobId}/fire")
    @Operation(summary = "Fast-forward a timer: move it to the executable queue so the async executor runs it now")
    public Map<String, Object> fireTimer(@PathVariable String jobId) {
        Job job = managementService.createTimerJobQuery().jobId(jobId).singleResult();
        if (job != null && !ScopeTypes.CMMN.equals(job.getScopeType())) {
            managementService.moveTimerToExecutableJob(jobId);
        } else {
            cmmnManagementService.moveTimerToExecutableJob(jobId);
        }
        return Map.of("moved", jobId);
    }

    @GetMapping("/dead-letter")
    @Operation(summary = "Jobs that failed all retries")
    public List<JobView> deadLetter() {
        return distinct(Stream.concat(
                managementService.createDeadLetterJobQuery().list().stream(),
                cmmnManagementService.createDeadLetterJobQuery().list().stream()));
    }

    @GetMapping("/dead-letter/{jobId}/stacktrace")
    public String stacktrace(@PathVariable String jobId) {
        return managementService.getDeadLetterJobExceptionStacktrace(jobId);
    }

    @PostMapping("/dead-letter/{jobId}/retry")
    @Operation(summary = "Move a dead-letter job back to the executable queue")
    public Map<String, Object> retry(@PathVariable String jobId, @RequestParam(defaultValue = "3") int retries) {
        Job job = managementService.createDeadLetterJobQuery().jobId(jobId).singleResult();
        if (job != null && !ScopeTypes.CMMN.equals(job.getScopeType())) {
            managementService.moveDeadLetterJobToExecutableJob(jobId, retries);
        } else {
            cmmnManagementService.moveDeadLetterJobToExecutableJob(jobId, retries);
        }
        return Map.of("retried", jobId, "retries", retries);
    }

    private static List<JobView> distinct(Stream<Job> jobs) {
        Map<String, JobView> byId = new LinkedHashMap<>();
        jobs.forEach(job -> byId.putIfAbsent(job.getId(), view(job)));
        return List.copyOf(byId.values());
    }

    private static JobView view(Job job) {
        String engine = ScopeTypes.CMMN.equals(job.getScopeType()) ? "cmmn" : "bpmn";
        return new JobView(job.getId(), job.getJobHandlerType(), engine, job.getProcessInstanceId(), job.getScopeId(), job.getElementId(),
                job.getElementName(), job.getDuedate(), job.getRetries(), job.getExceptionMessage());
    }
}
