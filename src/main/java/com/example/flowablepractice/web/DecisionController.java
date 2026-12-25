package com.example.flowablepractice.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.flowable.dmn.api.DecisionExecutionAuditContainer;
import org.flowable.dmn.api.DmnDecision;
import org.flowable.dmn.api.DmnDecisionService;
import org.flowable.dmn.api.DmnRepositoryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/decisions")
@Tag(name = "DMN", description = "Evaluate decision tables directly (standalone DMN engine usage)")
public class DecisionController {

    private final DmnDecisionService decisionService;
    private final DmnRepositoryService dmnRepositoryService;

    public DecisionController(DmnDecisionService decisionService, DmnRepositoryService dmnRepositoryService) {
        this.decisionService = decisionService;
        this.dmnRepositoryService = dmnRepositoryService;
    }

    @GetMapping
    @Operation(summary = "List deployed decisions (latest versions)")
    public List<Map<String, Object>> list() {
        return dmnRepositoryService.createDecisionQuery().latestVersion().list().stream()
                .map(DecisionController::toMap)
                .toList();
    }

    @PostMapping("/{decisionKey}/evaluate")
    @Operation(summary = "Evaluate a decision, e.g. loanRiskDecision with {\"creditScore\":650,\"loanAmount\":80000}")
    public Object evaluate(@PathVariable String decisionKey, @RequestBody Map<String, Object> variables,
                           @RequestParam(defaultValue = "false") boolean audit) {
        if (audit) {
            DecisionExecutionAuditContainer container = decisionService.createExecuteDecisionBuilder()
                    .decisionKey(decisionKey).variables(variables).executeWithAuditTrail();
            return container;
        }
        return decisionService.createExecuteDecisionBuilder().decisionKey(decisionKey).variables(variables).execute();
    }

    private static Map<String, Object> toMap(DmnDecision decision) {
        return Map.of("id", decision.getId(), "key", decision.getKey(), "name", String.valueOf(decision.getName()),
                "version", decision.getVersion());
    }
}
