package com.example.flowablepractice.web;

import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * Request / response records used by the practice REST API.
 */
public final class ApiModels {

    private ApiModels() {
    }

    public record LoanRequest(String applicantName, Long loanAmount, Long monthlyIncome, String loanPurpose, String requestedBy) {
    }

    public record LeaveRequest(String employee, String startDate, String endDate, String leaveType, String reason) {
    }

    public record OrderRequest(String orderId, String customer, List<String> items, boolean express, boolean giftWrap,
                               boolean failQualityCheck, boolean simulateCarrierOutage) {
    }

    public record CustomerRequest(String customerId, String customerName, String segment) {
    }

    public record ClaimRequest(String claimId, String claimantName, String policyNumber, Long claimAmount, String incidentDate,
                               String description, String reportedBy) {
    }

    public record CompleteTaskRequest(String userId, Map<String, Object> variables, String outcome) {
    }

    public record InstanceView(String id, String definitionKey, String businessKey, boolean ended, Date startTime,
                               List<String> activeActivities, Map<String, Object> variables) {
    }

    public record ActivityView(String activityId, String activityName, String activityType, String assignee,
                               Date startTime, Date endTime, Long durationInMillis) {
    }

    public record TaskView(String id, String name, String assignee, String owner, int priority, Date createTime, Date dueDate,
                           String formKey, String scopeType, String processInstanceId, String caseInstanceId, String taskDefinitionKey) {
    }

    public record PlanItemView(String id, String name, String planItemDefinitionId, String planItemDefinitionType, String state,
                               String stageInstanceId) {
    }

    public record CaseView(String id, String caseDefinitionKey, String businessKey, String state, Date startTime,
                           List<PlanItemView> planItems, Map<String, Object> variables) {
    }

    public record JobView(String id, String jobType, String engine, String processInstanceId, String scopeId, String elementId,
                          String elementName, Date dueDate, int retries, String exceptionMessage) {
    }
}
