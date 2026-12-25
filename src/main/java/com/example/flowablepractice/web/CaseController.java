package com.example.flowablepractice.web;

import com.example.flowablepractice.web.ApiModels.CaseView;
import com.example.flowablepractice.web.ApiModels.ClaimRequest;
import com.example.flowablepractice.web.ApiModels.PlanItemView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.flowable.cmmn.api.CmmnHistoryService;
import org.flowable.cmmn.api.CmmnRuntimeService;
import org.flowable.cmmn.api.history.HistoricCaseInstance;
import org.flowable.cmmn.api.runtime.CaseInstance;
import org.flowable.cmmn.api.runtime.PlanItemInstance;
import org.flowable.cmmn.api.runtime.PlanItemInstanceState;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.variable.api.history.HistoricVariableInstance;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/cases")
@Tag(name = "CMMN cases", description = "Insurance claim case: stages, milestones, sentries, manual activation, event listeners")
public class CaseController {

    private final CmmnRuntimeService cmmnRuntimeService;
    private final CmmnHistoryService cmmnHistoryService;

    public CaseController(CmmnRuntimeService cmmnRuntimeService, CmmnHistoryService cmmnHistoryService) {
        this.cmmnRuntimeService = cmmnRuntimeService;
        this.cmmnHistoryService = cmmnHistoryService;
    }

    @PostMapping("/claims")
    @Operation(summary = "Start an insuranceClaim case")
    public CaseView startClaim(@RequestBody ClaimRequest request) {
        String claimId = request.claimId() != null ? request.claimId() : "CLM-" + UUID.randomUUID().toString().substring(0, 8);
        Map<String, Object> variables = new HashMap<>();
        variables.put("claimId", claimId);
        variables.put("claimantName", request.claimantName());
        variables.put("policyNumber", request.policyNumber());
        variables.put("claimAmount", request.claimAmount());
        variables.put("incidentDate", request.incidentDate());
        variables.put("description", request.description());
        CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceBuilder()
                .caseDefinitionKey("insuranceClaim")
                .businessKey(claimId)
                .name("Claim " + claimId + " - " + request.claimantName())
                .variables(variables)
                .start();
        return get(caseInstance.getId());
    }

    @GetMapping("/{caseInstanceId}")
    @Operation(summary = "Case state, all plan items with their state, and variables")
    public CaseView get(@PathVariable String caseInstanceId) {
        HistoricCaseInstance caseInstance = cmmnHistoryService.createHistoricCaseInstanceQuery().caseInstanceId(caseInstanceId).singleResult();
        if (caseInstance == null) {
            throw new FlowableObjectNotFoundException("Unknown case instance " + caseInstanceId);
        }
        List<PlanItemView> planItems = cmmnHistoryService.createHistoricPlanItemInstanceQuery()
                .planItemInstanceCaseInstanceId(caseInstanceId).list().stream()
                .map(item -> new PlanItemView(item.getId(), item.getName(), item.getPlanItemDefinitionId(), item.getPlanItemDefinitionType(),
                        item.getState(), item.getStageInstanceId()))
                .toList();
        Map<String, Object> variables = cmmnHistoryService.createHistoricVariableInstanceQuery().caseInstanceId(caseInstanceId).list().stream()
                .filter(variable -> variable.getValue() != null)
                .collect(Collectors.toMap(HistoricVariableInstance::getVariableName, HistoricVariableInstance::getValue, (a, b) -> b, LinkedHashMap::new));
        return new CaseView(caseInstance.getId(), caseInstance.getCaseDefinitionKey(), caseInstance.getBusinessKey(), caseInstance.getState(),
                caseInstance.getStartTime(), planItems, variables);
    }

    @PostMapping("/{caseInstanceId}/plan-items/{planItemDefinitionId}/start")
    @Operation(summary = "Manually start an enabled plan item, e.g. requestMoreInfo (manual activation rule)")
    public CaseView startPlanItem(@PathVariable String caseInstanceId, @PathVariable String planItemDefinitionId) {
        cmmnRuntimeService.startPlanItemInstance(findPlanItem(caseInstanceId, planItemDefinitionId, PlanItemInstanceState.ENABLED).getId());
        return get(caseInstanceId);
    }

    @PostMapping("/{caseInstanceId}/plan-items/{planItemDefinitionId}/trigger")
    @Operation(summary = "Trigger an available user event listener, e.g. cancelClaim")
    public CaseView trigger(@PathVariable String caseInstanceId, @PathVariable String planItemDefinitionId) {
        cmmnRuntimeService.triggerPlanItemInstance(findPlanItem(caseInstanceId, planItemDefinitionId, PlanItemInstanceState.AVAILABLE).getId());
        return get(caseInstanceId);
    }

    private PlanItemInstance findPlanItem(String caseInstanceId, String planItemDefinitionId, String state) {
        PlanItemInstance planItem = cmmnRuntimeService.createPlanItemInstanceQuery()
                .caseInstanceId(caseInstanceId)
                .planItemDefinitionId(planItemDefinitionId)
                .planItemInstanceState(state)
                .singleResult();
        if (planItem == null) {
            throw new FlowableObjectNotFoundException("No " + state + " plan item '" + planItemDefinitionId + "' in case " + caseInstanceId);
        }
        return planItem;
    }
}
