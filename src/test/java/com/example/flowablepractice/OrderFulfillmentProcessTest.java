package com.example.flowablepractice;

import org.flowable.engine.runtime.Execution;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.job.api.Job;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class OrderFulfillmentProcessTest extends AbstractFlowableTest {

    private ProcessInstance startOrder(String orderId, boolean giftWrap, boolean failQualityCheck, boolean carrierOutage) {
        Map<String, Object> variables = new HashMap<>();
        variables.put("orderId", orderId);
        variables.put("customer", "Alice");
        variables.put("items", new ArrayList<>(List.of("book", "pen", "mug")));
        variables.put("express", true);
        variables.put("giftWrap", giftWrap);
        variables.put("failQualityCheck", failQualityCheck);
        variables.put("simulateCarrierOutage", carrierOutage);
        return runtimeService.startProcessInstanceByKey("orderFulfillment", orderId, variables);
    }

    private void pay(String processInstanceId) {
        pay(processInstanceId, true);
    }

    private void pay(String processInstanceId, boolean runJobs) {
        Execution execution = runtimeService.createExecutionQuery().processInstanceId(processInstanceId)
                .messageEventSubscriptionName("paymentReceived").singleResult();
        runtimeService.messageEventReceived("paymentReceived", execution.getId(), Map.of("paid", true));
        if (runJobs) {
            executeJobs();
        }
    }

    private void pickup(String orderId) {
        ProcessInstance shipment = runtimeService.createProcessInstanceQuery().processDefinitionKey("shipmentProcess")
                .processInstanceBusinessKey(orderId).singleResult();
        Execution waiting = runtimeService.createExecutionQuery().processInstanceId(shipment.getId())
                .activityId("waitForPickup").singleResult();
        runtimeService.trigger(waiting.getId());
        executeJobs();
    }

    @Test
    void happyPathWithGiftWrapCallActivityAndSignal() {
        long notificationsBefore = historyService.createHistoricProcessInstanceQuery().processDefinitionKey("orderShippedNotification").count();
        ProcessInstance order = startOrder("ORD-HAPPY", true, false, false);
        executeJobs();

        assertThat(historyService.createHistoricActivityInstanceQuery().processInstanceId(order.getId())
                .activityId("pickItems").finished().count()).isGreaterThanOrEqualTo(3);
        pay(order.getId());

        Task giftWrap = taskService.createTaskQuery().processInstanceId(order.getId()).singleResult();
        assertThat(giftWrap.getTaskDefinitionKey()).isEqualTo("giftWrap");
        taskService.complete(giftWrap.getId());
        executeJobs();

        pickup("ORD-HAPPY");

        assertThat(isEnded(order.getId())).isTrue();
        assertThat(historicVariables(order.getId()))
                .containsEntry("trackingNumber", "TRK-ORD-HAPPY")
                .containsEntry("shippingMethod", "EXPRESS")
                .containsEntry("qualityChecked", true);
        assertThat(historyService.createHistoricProcessInstanceQuery().processDefinitionKey("orderShippedNotification").count())
                .isEqualTo(notificationsBefore + 1);
    }

    @Test
    void paymentTimeoutCompensatesInventoryReservation() {
        ProcessInstance order = startOrder("ORD-TIMEOUT", false, false, false);
        executeJobs();
        assertThat(runtimeService.getVariable(order.getId(), "inventoryReserved")).isEqualTo(true);

        fireTimer(order.getId());

        assertThat(isEnded(order.getId())).isTrue();
        assertThat(completedEndEvents(order.getId())).contains("endCancelled");
        assertThat(historicVariables(order.getId())).containsEntry("inventoryReleased", true);
    }

    @Test
    void packagingErrorBoundaryLeadsToRepackageTask() {
        ProcessInstance order = startOrder("ORD-REPACK", false, true, false);
        executeJobs();
        pay(order.getId());

        Task repackage = taskService.createTaskQuery().processInstanceId(order.getId()).singleResult();
        assertThat(repackage.getTaskDefinitionKey()).isEqualTo("repackage");
        taskService.complete(repackage.getId());
        executeJobs();

        pickup("ORD-REPACK");
        assertThat(isEnded(order.getId())).isTrue();
    }

    @Test
    void failingAsyncJobCanBeMovedToDeadLetterAndRetried() {
        ProcessInstance order = startOrder("ORD-OUTAGE", false, false, true);
        executeJobs();
        pay(order.getId(), false);
        executeJobsIgnoringFailures();

        ProcessInstance shipment = runtimeService.createProcessInstanceQuery().superProcessInstanceId(order.getId()).singleResult();
        Job retryTimer = managementService.createTimerJobQuery().processInstanceId(shipment.getId()).singleResult();
        assertThat(retryTimer.getExceptionMessage()).contains("Carrier API unavailable");

        Job deadLetter = managementService.moveJobToDeadLetterJob(managementService.moveTimerToExecutableJob(retryTimer.getId()).getId());
        assertThat(managementService.getDeadLetterJobExceptionStacktrace(deadLetter.getId())).contains("Carrier API unavailable");

        runtimeService.setVariable(shipment.getId(), "simulateCarrierOutage", false);
        managementService.moveDeadLetterJobToExecutableJob(deadLetter.getId(), 3);
        executeJobs();
        pickup("ORD-OUTAGE");

        assertThat(isEnded(order.getId())).isTrue();
        assertThat(historicVariables(order.getId())).containsEntry("trackingNumber", "TRK-ORD-OUTAGE");
    }
}
