package com.example.flowablepractice;

import org.flowable.cmmn.api.CmmnManagementService;
import org.flowable.cmmn.api.CmmnRuntimeService;
import org.flowable.cmmn.api.CmmnTaskService;
import org.flowable.engine.HistoryService;
import org.flowable.engine.IdentityService;
import org.flowable.engine.ManagementService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.job.api.Job;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Tests run against H2 with the async executor switched off; async jobs are executed explicitly with {@link #executeJobs()}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
@ActiveProfiles("test")
public abstract class AbstractFlowableTest {

    @Autowired
    protected RuntimeService runtimeService;
    @Autowired
    protected TaskService taskService;
    @Autowired
    protected HistoryService historyService;
    @Autowired
    protected ManagementService managementService;
    @Autowired
    protected IdentityService identityService;
    @Autowired
    protected CmmnRuntimeService cmmnRuntimeService;
    @Autowired
    protected CmmnTaskService cmmnTaskService;
    @Autowired
    protected CmmnManagementService cmmnManagementService;

    protected void executeJobs() {
        executeJobs(false);
    }

    /** Failing jobs get their retries decremented and are moved to the timer table (retry wait), like in the async executor. */
    protected void executeJobsIgnoringFailures() {
        executeJobs(true);
    }

    private void execute(Runnable jobExecution, boolean ignoreFailures) {
        try {
            jobExecution.run();
        } catch (RuntimeException e) {
            if (!ignoreFailures) {
                throw e;
            }
        }
    }

    private void executeJobs(boolean ignoreFailures) {
        for (int round = 0; round < 50; round++) {
            List<Job> bpmnJobs = managementService.createJobQuery().list();
            List<Job> cmmnJobs = cmmnManagementService.createJobQuery().list();
            if (bpmnJobs.isEmpty() && cmmnJobs.isEmpty()) {
                return;
            }
            bpmnJobs.stream().filter(job -> !"cmmn".equals(job.getScopeType())).forEach(job -> execute(() -> managementService.executeJob(job.getId()), ignoreFailures));
            cmmnJobs.stream().filter(job -> "cmmn".equals(job.getScopeType())).forEach(job -> execute(() -> cmmnManagementService.executeJob(job.getId()), ignoreFailures));
        }
        throw new IllegalStateException("Jobs keep being created - possible endless loop");
    }

    protected void fireTimer(String processInstanceId) {
        Job timer = managementService.createTimerJobQuery().processInstanceId(processInstanceId).singleResult();
        managementService.moveTimerToExecutableJob(timer.getId());
        executeJobs();
    }

    protected boolean isEnded(String processInstanceId) {
        return runtimeService.createProcessInstanceQuery().processInstanceId(processInstanceId).count() == 0;
    }

    protected Map<String, Object> historicVariables(String processInstanceId) {
        Map<String, Object> variables = new java.util.HashMap<>();
        historyService.createHistoricVariableInstanceQuery().processInstanceId(processInstanceId).list()
                .forEach(variable -> variables.put(variable.getVariableName(), variable.getValue()));
        return variables;
    }

    protected List<String> completedEndEvents(String processInstanceId) {
        return historyService.createHistoricActivityInstanceQuery().processInstanceId(processInstanceId)
                .activityType("endEvent").list().stream().map(activity -> activity.getActivityId()).toList();
    }

    protected <T> T asUser(String userId, Supplier<T> action) {
        identityService.setAuthenticatedUserId(userId);
        try {
            return action.get();
        } finally {
            identityService.setAuthenticatedUserId(null);
        }
    }
}
