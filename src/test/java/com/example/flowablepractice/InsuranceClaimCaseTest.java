package com.example.flowablepractice;

import org.flowable.cmmn.api.CmmnHistoryService;
import org.flowable.cmmn.api.runtime.CaseInstance;
import org.flowable.cmmn.api.runtime.PlanItemInstance;
import org.flowable.job.api.Job;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class InsuranceClaimCaseTest extends AbstractFlowableTest {

    @Autowired
    private CmmnHistoryService cmmnHistoryService;

    private CaseInstance startClaim(long amount) {
        return cmmnRuntimeService.createCaseInstanceBuilder()
                .caseDefinitionKey("insuranceClaim")
                .businessKey("CLM-TEST")
                .variables(Map.of("claimId", "CLM-TEST", "claimantName", "Alice", "policyNumber", "P-1", "claimAmount", amount))
                .start();
    }

    private Task task(String caseInstanceId, String definitionKey) {
        return cmmnTaskService.createTaskQuery().caseInstanceId(caseInstanceId).taskDefinitionKey(definitionKey).singleResult();
    }

    private void complete(String caseInstanceId, String definitionKey, Map<String, Object> variables) {
        cmmnTaskService.complete(task(caseInstanceId, definitionKey).getId(), variables);
        executeJobs();
    }

    private void registerAndAssess(String caseInstanceId, long amount, String severity) {
        complete(caseInstanceId, "registerClaim", Map.of());
        Map<String, Object> assessment = new HashMap<>();
        assessment.put("claimAmount", amount);
        assessment.put("damageSeverity", severity);
        complete(caseInstanceId, "assessDamage", assessment);
    }

    private boolean isCaseEnded(String caseInstanceId) {
        return cmmnRuntimeService.createCaseInstanceQuery().caseInstanceId(caseInstanceId).count() == 0;
    }

    private Object caseVariable(String caseInstanceId, String name) {
        return cmmnHistoryService.createHistoricVariableInstanceQuery().caseInstanceId(caseInstanceId).variableName(name)
                .singleResult().getValue();
    }

    @Test
    void smallClaimIsAutoApprovedAndPaidByBpmnProcess() {
        CaseInstance claim = startClaim(1_000);
        assertThat(task(claim.getId(), "registerClaim")).isNotNull();

        registerAndAssess(claim.getId(), 1_000, "Minor");

        assertThat(isCaseEnded(claim.getId())).isTrue();
        assertThat(caseVariable(claim.getId(), "claimDecision")).isEqualTo("AUTO_APPROVE");
        assertThat((String) caseVariable(claim.getId(), "paymentReference")).startsWith("PAY-");
        assertThat(cmmnHistoryService.createHistoricMilestoneInstanceQuery().milestoneInstanceCaseInstanceId(claim.getId()).list())
                .extracting("name").containsExactlyInAnyOrder("Claim registered", "Claim paid");
    }

    @Test
    void largeClaimNeedsManualReview() {
        CaseInstance claim = startClaim(9_000);
        registerAndAssess(claim.getId(), 9_000, "Major");

        Task review = task(claim.getId(), "manualReview");
        assertThat(cmmnTaskService.createTaskQuery().taskId(review.getId()).taskCandidateGroup("managers").count()).isEqualTo(1);
        complete(claim.getId(), "manualReview", Map.of("manualDecision", "Approve"));

        assertThat(isCaseEnded(claim.getId())).isTrue();
        assertThat(caseVariable(claim.getId(), "paymentReference")).isNotNull();
    }

    @Test
    void totalLossIsRejectedWithoutPayment() {
        CaseInstance claim = startClaim(20_000);
        registerAndAssess(claim.getId(), 20_000, "Total loss");

        assertThat(isCaseEnded(claim.getId())).isTrue();
        assertThat(caseVariable(claim.getId(), "claimDecision")).isEqualTo("REJECT");
        assertThat(cmmnHistoryService.createHistoricVariableInstanceQuery().caseInstanceId(claim.getId())
                .variableName("paymentReference").count()).isZero();
    }

    @Test
    void manuallyActivatedRepeatableTask() {
        CaseInstance claim = startClaim(9_000);
        complete(claim.getId(), "registerClaim", Map.of());

        for (int i = 0; i < 2; i++) {
            PlanItemInstance enabled = cmmnRuntimeService.createPlanItemInstanceQuery().caseInstanceId(claim.getId())
                    .planItemDefinitionId("requestMoreInfo").planItemInstanceStateEnabled().singleResult();
            assertThat(enabled).as("enabled instance #%d", i + 1).isNotNull();
            cmmnRuntimeService.startPlanItemInstance(enabled.getId());
            complete(claim.getId(), "requestMoreInfo", Map.of());
        }
        assertThat(cmmnHistoryService.createHistoricTaskInstanceQuery().caseInstanceId(claim.getId())
                .taskDefinitionKey("requestMoreInfo").finished().count()).isEqualTo(2);
    }

    @Test
    void slaTimerCreatesEscalationTask() {
        CaseInstance claim = startClaim(1_000);
        Job timer = cmmnManagementService.createTimerJobQuery().caseInstanceId(claim.getId()).singleResult();
        cmmnManagementService.moveTimerToExecutableJob(timer.getId());
        executeJobs();

        assertThat(task(claim.getId(), "escalateClaim")).isNotNull();
    }

    @Test
    void userEventListenerCancelsTheCase() {
        CaseInstance claim = startClaim(1_000);
        PlanItemInstance cancel = cmmnRuntimeService.createPlanItemInstanceQuery().caseInstanceId(claim.getId())
                .planItemDefinitionId("cancelClaim").planItemInstanceStateAvailable().singleResult();
        cmmnRuntimeService.triggerPlanItemInstance(cancel.getId());

        assertThat(isCaseEnded(claim.getId())).isTrue();
        assertThat(cmmnHistoryService.createHistoricCaseInstanceQuery().caseInstanceId(claim.getId()).singleResult().getState())
                .isEqualTo("terminated");
    }
}
