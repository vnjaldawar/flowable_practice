package com.example.flowablepractice;

import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LeaveRequestProcessTest extends AbstractFlowableTest {

    private ProcessInstance startLeave() {
        return asUser("john", () -> runtimeService.startProcessInstanceByKey("leaveRequest",
                Map.of("startDate", "2027-01-04", "endDate", "2027-01-08", "reason", "Holiday")));
    }

    private Task singleTask(String processInstanceId) {
        return taskService.createTaskQuery().processInstanceId(processInstanceId).singleResult();
    }

    @Test
    void approvedLeave() {
        ProcessInstance instance = startLeave();
        executeJobs();

        Task approval = singleTask(instance.getId());
        assertThat(approval.getName()).isEqualTo("Approve 5 day(s) leave for john");
        taskService.claim(approval.getId(), "mary");
        taskService.complete(approval.getId(), Map.of("decision", "Approve"));
        executeJobs();

        assertThat(completedEndEvents(instance.getId())).containsExactly("endApproved");
        assertThat(historicVariables(instance.getId())).containsEntry("reviewedBy", "mary");
    }

    @Test
    void rejectedLeaveGoesBackToInitiatorWhoResubmits() {
        ProcessInstance instance = startLeave();
        executeJobs();
        taskService.complete(singleTask(instance.getId()).getId(), Map.of("decision", "Reject"));

        Task adjust = singleTask(instance.getId());
        assertThat(adjust.getTaskDefinitionKey()).isEqualTo("adjustRequest");
        assertThat(adjust.getAssignee()).isEqualTo("john");
        taskService.complete(adjust.getId(), Map.of("resubmit", "Yes", "endDate", "2027-01-05"));
        executeJobs();

        Task secondApproval = singleTask(instance.getId());
        assertThat(secondApproval.getName()).isEqualTo("Approve 2 day(s) leave for john");
    }

    @Test
    void escalationTimerCreatesHrTask() {
        ProcessInstance instance = startLeave();
        executeJobs();
        fireTimer(instance.getId());

        assertThat(taskService.createTaskQuery().processInstanceId(instance.getId()).taskCandidateGroup("hr").count()).isEqualTo(1);
        assertThat(runtimeService.getVariable(instance.getId(), "escalated")).isEqualTo(true);
    }

    @Test
    void cancelMessageTriggersEventSubProcess() {
        ProcessInstance instance = startLeave();
        executeJobs();

        String executionId = runtimeService.createExecutionQuery().processInstanceId(instance.getId())
                .messageEventSubscriptionName("cancelLeaveRequest").singleResult().getId();
        runtimeService.messageEventReceived("cancelLeaveRequest", executionId);
        executeJobs();

        assertThat(isEnded(instance.getId())).isTrue();
        assertThat(completedEndEvents(instance.getId())).contains("cancelEnd");
    }
}
