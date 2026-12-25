package com.example.flowablepractice;

import com.example.flowablepractice.event.CustomerEventChannelAdapter;
import org.flowable.dmn.api.DmnDecisionService;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DecisionsAndEventsTest extends AbstractFlowableTest {

    @Autowired
    private DmnDecisionService dmnDecisionService;
    @Autowired
    private CustomerEventChannelAdapter customerEventAdapter;
    @Autowired
    private TestRestTemplate restTemplate;

    private Object evaluate(String decisionKey, Map<String, Object> variables) {
        return dmnDecisionService.createExecuteDecisionBuilder().decisionKey(decisionKey).variables(variables)
                .executeWithSingleResult().values().iterator().next();
    }

    @Test
    void loanRiskDecisionTable() {
        assertThat(evaluate("loanRiskDecision", Map.of("creditScore", 760, "loanAmount", 20_000))).isEqualTo("LOW");
        assertThat(evaluate("loanRiskDecision", Map.of("creditScore", 660, "loanAmount", 80_000))).isEqualTo("MEDIUM");
        assertThat(evaluate("loanRiskDecision", Map.of("creditScore", 520, "loanAmount", 300_000))).isEqualTo("HIGH");
    }

    @Test
    void claimApprovalDecisionTable() {
        assertThat(evaluate("claimApprovalDecision", Map.of("claimAmount", 1_000, "damageSeverity", "Minor"))).isEqualTo("AUTO_APPROVE");
        assertThat(evaluate("claimApprovalDecision", Map.of("claimAmount", 9_000, "damageSeverity", "Major"))).isEqualTo("MANUAL_REVIEW");
        assertThat(evaluate("claimApprovalDecision", Map.of("claimAmount", 9_000, "damageSeverity", "Total loss"))).isEqualTo("REJECT");
    }

    @Test
    void messageStartEvent() {
        ProcessInstance instance = runtimeService.startProcessInstanceByMessage("newCustomer",
                Map.of("customerId", "C-1", "customerName", "Acme"));
        Task task = taskService.createTaskQuery().processInstanceId(instance.getId()).singleResult();
        assertThat(task.getName()).isEqualTo("Welcome call to Acme");
    }

    @Test
    void eventRegistryStartEvent() {
        long before = runtimeService.createProcessInstanceQuery().processDefinitionKey("customerRegisteredEvent").count();
        customerEventAdapter.publish("{\"customerId\":\"C-2\",\"customerName\":\"Globex\",\"segment\":\"Enterprise\"}");

        assertThat(runtimeService.createProcessInstanceQuery().processDefinitionKey("customerRegisteredEvent").count()).isEqualTo(before + 1);
        assertThat(taskService.createTaskQuery().taskNameLike("%Globex (Enterprise)%").count()).isEqualTo(1);
    }

    @Test
    void restApiStartsLoanAndExposesDiagram() {
        @SuppressWarnings("unchecked")
        Map<String, Object> started = restTemplate.postForObject("/api/processes/loans",
                Map.of("applicantName", "Rest Client", "loanAmount", 10_000, "requestedBy", "john"), Map.class);
        assertThat(started).containsKey("id");
        executeJobs();

        String id = (String) started.get("id");
        assertThat(restTemplate.getForEntity("/api/processes/" + id + "/diagram", byte[].class).getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(restTemplate.getForObject("/api/processes/" + id + "/history", String.class)).contains("validateApplication");
    }
}
