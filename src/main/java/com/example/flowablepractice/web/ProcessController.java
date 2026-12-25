package com.example.flowablepractice.web;

import com.example.flowablepractice.web.ApiModels.ActivityView;
import com.example.flowablepractice.web.ApiModels.CustomerRequest;
import com.example.flowablepractice.web.ApiModels.InstanceView;
import com.example.flowablepractice.web.ApiModels.LeaveRequest;
import com.example.flowablepractice.web.ApiModels.LoanRequest;
import com.example.flowablepractice.web.ApiModels.OrderRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.flowable.bpmn.BpmnAutoLayout;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.engine.HistoryService;
import org.flowable.engine.IdentityService;
import org.flowable.engine.ProcessEngineConfiguration;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.engine.runtime.Execution;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.image.ProcessDiagramGenerator;
import org.flowable.variable.api.history.HistoricVariableInstance;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/processes")
@Tag(name = "BPMN processes", description = "Start the demo processes and interact with running instances")
public class ProcessController {

    private final RuntimeService runtimeService;
    private final HistoryService historyService;
    private final RepositoryService repositoryService;
    private final IdentityService identityService;
    private final ProcessEngineConfiguration processEngineConfiguration;

    public ProcessController(RuntimeService runtimeService, HistoryService historyService, RepositoryService repositoryService,
                             IdentityService identityService, ProcessEngineConfiguration processEngineConfiguration) {
        this.runtimeService = runtimeService;
        this.historyService = historyService;
        this.repositoryService = repositoryService;
        this.identityService = identityService;
        this.processEngineConfiguration = processEngineConfiguration;
    }

    @GetMapping("/definitions")
    @Operation(summary = "List deployed process definitions (latest versions)")
    public List<Map<String, Object>> definitions() {
        return repositoryService.createProcessDefinitionQuery().latestVersion().orderByProcessDefinitionKey().asc().list().stream()
                .map(definition -> Map.<String, Object>of("id", definition.getId(), "key", definition.getKey(),
                        "name", String.valueOf(definition.getName()), "version", definition.getVersion()))
                .toList();
    }

    @PostMapping("/loans")
    @Operation(summary = "Start loanApplication (BPMN + HTTP task + Groovy + DMN + user tasks)")
    public InstanceView startLoan(@RequestBody LoanRequest request) {
        Map<String, Object> variables = new HashMap<>();
        variables.put("applicantName", request.applicantName());
        variables.put("loanAmount", request.loanAmount());
        variables.put("monthlyIncome", request.monthlyIncome());
        variables.put("loanPurpose", request.loanPurpose() != null ? request.loanPurpose() : "Other");
        String businessKey = "LOAN-" + shortId();
        return asUser(request.requestedBy(), () -> view(runtimeService.startProcessInstanceByKey("loanApplication", businessKey, variables)));
    }

    @PostMapping("/leaves")
    @Operation(summary = "Start leaveRequest as the given employee (becomes the 'initiator')")
    public InstanceView startLeave(@RequestBody LeaveRequest request) {
        Map<String, Object> variables = new HashMap<>();
        variables.put("startDate", request.startDate());
        variables.put("endDate", request.endDate());
        variables.put("leaveType", request.leaveType() != null ? request.leaveType() : "Vacation");
        variables.put("reason", request.reason());
        String businessKey = "LEAVE-" + shortId();
        return asUser(request.employee(), () -> view(runtimeService.startProcessInstanceByKey("leaveRequest", businessKey, variables)));
    }

    @PostMapping("/leaves/{processInstanceId}/cancel")
    @Operation(summary = "Correlate message 'cancelLeaveRequest' -> interrupting event sub process")
    public InstanceView cancelLeave(@PathVariable String processInstanceId) {
        return correlateMessage(processInstanceId, "cancelLeaveRequest", Map.of());
    }

    @PostMapping("/orders")
    @Operation(summary = "Start orderFulfillment (multi-instance, compensation, event gateway, call activity, signal)")
    public InstanceView startOrder(@RequestBody OrderRequest request) {
        String orderId = request.orderId() != null ? request.orderId() : "ORD-" + shortId();
        Map<String, Object> variables = new HashMap<>();
        variables.put("orderId", orderId);
        variables.put("customer", request.customer());
        variables.put("items", new ArrayList<>(request.items() != null && !request.items().isEmpty() ? request.items() : List.of("book")));
        variables.put("express", request.express());
        variables.put("giftWrap", request.giftWrap());
        variables.put("failQualityCheck", request.failQualityCheck());
        variables.put("simulateCarrierOutage", request.simulateCarrierOutage());
        return view(runtimeService.startProcessInstanceByKey("orderFulfillment", orderId, variables));
    }

    @PostMapping("/orders/{processInstanceId}/payment")
    @Operation(summary = "Correlate message 'paymentReceived' (wins the event-based gateway)")
    public InstanceView payOrder(@PathVariable String processInstanceId) {
        return correlateMessage(processInstanceId, "paymentReceived", Map.of("paid", true));
    }

    @PostMapping("/orders/{orderId}/pickup")
    @Operation(summary = "Trigger the receive task 'waitForPickup' in the called shipmentProcess")
    public Map<String, Object> pickup(@PathVariable String orderId) {
        ProcessInstance shipment = runtimeService.createProcessInstanceQuery()
                .processDefinitionKey("shipmentProcess")
                .processInstanceBusinessKey(orderId)
                .singleResult();
        Execution execution = shipment == null ? null : runtimeService.createExecutionQuery()
                .processInstanceId(shipment.getId())
                .activityId("waitForPickup")
                .singleResult();
        if (execution == null) {
            throw new FlowableObjectNotFoundException("No shipment waiting for pickup for order " + orderId);
        }
        runtimeService.trigger(execution.getId());
        return Map.of("orderId", orderId, "triggeredExecution", execution.getId());
    }

    @PostMapping("/customers")
    @Operation(summary = "Start customerOnboarding via message start event 'newCustomer'")
    public InstanceView newCustomer(@RequestBody CustomerRequest request) {
        Map<String, Object> variables = new HashMap<>();
        variables.put("customerId", request.customerId() != null ? request.customerId() : shortId());
        variables.put("customerName", request.customerName());
        return view(runtimeService.startProcessInstanceByMessage("newCustomer", variables));
    }

    @PostMapping("/signals/{signalName}")
    @Operation(summary = "Broadcast a signal, e.g. orderShipped")
    public Map<String, Object> signal(@PathVariable String signalName, @RequestBody(required = false) Map<String, Object> variables) {
        runtimeService.signalEventReceived(signalName, variables != null ? variables : Map.of());
        return Map.of("signal", signalName, "broadcast", true);
    }

    @PostMapping("/{processInstanceId}/messages/{messageName}")
    @Operation(summary = "Correlate any message to a running process instance")
    public InstanceView message(@PathVariable String processInstanceId, @PathVariable String messageName,
                                @RequestBody(required = false) Map<String, Object> variables) {
        return correlateMessage(processInstanceId, messageName, variables != null ? variables : Map.of());
    }

    @GetMapping("/{processInstanceId}")
    @Operation(summary = "Status, active activities and variables (works for running and finished instances)")
    public InstanceView get(@PathVariable String processInstanceId) {
        ProcessInstance running = runtimeService.createProcessInstanceQuery().processInstanceId(processInstanceId).singleResult();
        if (running != null) {
            return view(running);
        }
        HistoricProcessInstance historic = historyService.createHistoricProcessInstanceQuery().processInstanceId(processInstanceId).singleResult();
        if (historic == null) {
            throw new FlowableObjectNotFoundException("Unknown process instance " + processInstanceId);
        }
        Map<String, Object> variables = historyService.createHistoricVariableInstanceQuery().processInstanceId(processInstanceId).list().stream()
                .filter(variable -> variable.getValue() != null)
                .collect(Collectors.toMap(HistoricVariableInstance::getVariableName, HistoricVariableInstance::getValue, (a, b) -> b, LinkedHashMap::new));
        return new InstanceView(historic.getId(), historic.getProcessDefinitionKey(), historic.getBusinessKey(), true,
                historic.getStartTime(), List.of(), variables);
    }

    @PutMapping("/{processInstanceId}/variables")
    @Operation(summary = "Set process variables (e.g. {\"simulateCarrierOutage\": false} before retrying a dead-letter job)")
    public InstanceView setVariables(@PathVariable String processInstanceId, @RequestBody Map<String, Object> variables) {
        runtimeService.setVariables(processInstanceId, variables);
        return get(processInstanceId);
    }

    @GetMapping("/{processInstanceId}/history")
    @Operation(summary = "Historic activity instances (audit trail)")
    public List<ActivityView> history(@PathVariable String processInstanceId) {
        return historyService.createHistoricActivityInstanceQuery().processInstanceId(processInstanceId)
                .orderByHistoricActivityInstanceStartTime().asc().list().stream()
                .map(activity -> new ActivityView(activity.getActivityId(), activity.getActivityName(), activity.getActivityType(),
                        activity.getAssignee(), activity.getStartTime(), activity.getEndTime(), activity.getDurationInMillis()))
                .toList();
    }

    @GetMapping(value = "/{processInstanceId}/diagram", produces = MediaType.IMAGE_PNG_VALUE)
    @Operation(summary = "Process diagram PNG with the active activities highlighted")
    public ResponseEntity<byte[]> diagram(@PathVariable String processInstanceId) throws IOException {
        HistoricProcessInstance instance = historyService.createHistoricProcessInstanceQuery().processInstanceId(processInstanceId).singleResult();
        if (instance == null) {
            throw new FlowableObjectNotFoundException("Unknown process instance " + processInstanceId);
        }
        BpmnModel bpmnModel = repositoryService.getBpmnModel(instance.getProcessDefinitionId());
        if (bpmnModel.getLocationMap().isEmpty()) {
            new BpmnAutoLayout(bpmnModel).execute();
        }
        List<String> active = instance.getEndTime() == null ? runtimeService.getActiveActivityIds(processInstanceId) : Collections.emptyList();
        ProcessDiagramGenerator generator = processEngineConfiguration.getProcessDiagramGenerator();
        try (InputStream image = generator.generateDiagram(bpmnModel, "png", active, Collections.emptyList(),
                processEngineConfiguration.getActivityFontName(), processEngineConfiguration.getLabelFontName(),
                processEngineConfiguration.getAnnotationFontName(), processEngineConfiguration.getClassLoader(), 1.0, true)) {
            return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(image.readAllBytes());
        }
    }

    private InstanceView correlateMessage(String processInstanceId, String messageName, Map<String, Object> variables) {
        Execution execution = runtimeService.createExecutionQuery()
                .processInstanceId(processInstanceId)
                .messageEventSubscriptionName(messageName)
                .singleResult();
        if (execution == null) {
            throw new FlowableObjectNotFoundException("Process instance " + processInstanceId + " is not waiting for message " + messageName);
        }
        runtimeService.messageEventReceived(messageName, execution.getId(), variables);
        return get(processInstanceId);
    }

    private InstanceView view(ProcessInstance instance) {
        if (instance.isEnded() || runtimeService.createProcessInstanceQuery().processInstanceId(instance.getId()).count() == 0) {
            return get(instance.getId());
        }
        return new InstanceView(instance.getId(), instance.getProcessDefinitionKey(), instance.getBusinessKey(), false,
                instance.getStartTime(), runtimeService.getActiveActivityIds(instance.getId()),
                runtimeService.getVariables(instance.getId()).entrySet().stream()
                        .filter(entry -> Objects.nonNull(entry.getValue()))
                        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> b, LinkedHashMap::new)));
    }

    private <T> T asUser(String userId, Supplier<T> action) {
        identityService.setAuthenticatedUserId(userId);
        try {
            return action.get();
        } finally {
            identityService.setAuthenticatedUserId(null);
        }
    }

    private static String shortId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
