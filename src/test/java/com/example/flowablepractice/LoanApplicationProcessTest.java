package com.example.flowablepractice;

import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.form.api.FormInfo;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LoanApplicationProcessTest extends AbstractFlowableTest {

    private ProcessInstance startLoan(String applicant, long amount) {
        return asUser("john", () -> runtimeService.startProcessInstanceByKey("loanApplication",
                Map.of("applicantName", applicant, "loanAmount", amount, "loanPurpose", "Car")));
    }

    @Test
    void lowRiskLoanIsApprovedAutomatically() {
        ProcessInstance instance = startLoan("Alice", 20_000);
        executeJobs();

        assertThat(isEnded(instance.getId())).isTrue();
        Map<String, Object> variables = historicVariables(instance.getId());
        assertThat(variables).containsEntry("creditScore", 760).containsEntry("riskLevel", "LOW").containsEntry("decision", "Approve");
        assertThat(completedEndEvents(instance.getId())).containsExactly("endApproved");
    }

    @Test
    void mediumRiskLoanNeedsUnderwriterAndCanBeCompletedWithForm() {
        ProcessInstance instance = startLoan("Average Joe", 80_000);
        executeJobs();

        Task task = taskService.createTaskQuery().processInstanceId(instance.getId()).singleResult();
        assertThat(task.getTaskDefinitionKey()).isEqualTo("underwriterReview");
        assertThat(taskService.createTaskQuery().taskId(task.getId()).taskCandidateUser("sam").count()).isEqualTo(1);
        assertThat(managementService.createTimerJobQuery().processInstanceId(instance.getId()).count()).isEqualTo(1);

        FormInfo form = taskService.getTaskFormModel(task.getId());
        assertThat(form.getKey()).isEqualTo("underwriterReviewForm");

        taskService.claim(task.getId(), "sam");
        taskService.completeTaskWithForm(task.getId(), form.getId(), null, Map.of("decision", "Approve", "reviewComment", "ok"));
        executeJobs();

        assertThat(isEnded(instance.getId())).isTrue();
        assertThat(completedEndEvents(instance.getId())).containsExactly("endApproved");
    }

    @Test
    void reviewReminderTimerIsNonInterrupting() {
        ProcessInstance instance = startLoan("Average Jane", 90_000);
        executeJobs();
        fireTimer(instance.getId());

        assertThat(historicVariables(instance.getId()).get("lastNotification")).asString().startsWith("Reminder");
        assertThat(taskService.createTaskQuery().processInstanceId(instance.getId()).count()).isEqualTo(1);
    }

    @Test
    void highRiskLoanRunsParallelChecksAndSeniorReview() {
        ProcessInstance instance = startLoan("Risky Rick", 300_000);
        executeJobs();

        Task task = taskService.createTaskQuery().processInstanceId(instance.getId()).singleResult();
        assertThat(task.getTaskDefinitionKey()).isEqualTo("seniorReview");
        assertThat(task.getPriority()).isEqualTo(80);
        Map<String, Object> variables = runtimeService.getVariables(instance.getId());
        assertThat(variables).containsKeys("fraudScore", "backgroundCheckAgency").containsEntry("riskLevel", "HIGH");

        taskService.complete(task.getId(), Map.of("decision", "Reject"));
        executeJobs();
        assertThat(completedEndEvents(instance.getId())).containsExactly("endRejected");
    }

    @Test
    void invalidApplicationIsCaughtByErrorBoundaryEvent() {
        ProcessInstance instance = startLoan("Bob", 0);
        executeJobs();

        assertThat(isEnded(instance.getId())).isTrue();
        assertThat(completedEndEvents(instance.getId())).isEqualTo(List.of("endInvalid"));
    }
}
