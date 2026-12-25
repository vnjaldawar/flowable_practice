package com.example.flowablepractice.web;

import com.example.flowablepractice.web.ApiModels.CompleteTaskRequest;
import com.example.flowablepractice.web.ApiModels.TaskView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.flowable.cmmn.api.CmmnTaskService;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.engine.TaskService;
import org.flowable.form.api.FormInfo;
import org.flowable.task.api.Task;
import org.flowable.task.api.TaskQuery;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Works for both BPMN user tasks and CMMN human tasks (they share the task service tables).
 */
@RestController
@RequestMapping("/api/tasks")
@Tag(name = "Tasks", description = "Query, claim and complete BPMN user tasks and CMMN human tasks")
public class TaskController {

    private final TaskService taskService;
    private final CmmnTaskService cmmnTaskService;

    public TaskController(TaskService taskService, CmmnTaskService cmmnTaskService) {
        this.taskService = taskService;
        this.cmmnTaskService = cmmnTaskService;
    }

    @GetMapping
    @Operation(summary = "List open tasks. candidateUser resolves the user's groups (e.g. sam -> underwriters)")
    public List<TaskView> list(@RequestParam(required = false) String assignee,
                               @RequestParam(required = false) String candidateUser,
                               @RequestParam(required = false) String candidateGroup,
                               @RequestParam(required = false) String processInstanceId,
                               @RequestParam(required = false) String caseInstanceId) {
        TaskQuery query = taskService.createTaskQuery();
        if (assignee != null) {
            query.taskAssignee(assignee);
        }
        if (candidateUser != null) {
            query.taskCandidateOrAssigned(candidateUser);
        }
        if (candidateGroup != null) {
            query.taskCandidateGroup(candidateGroup);
        }
        if (processInstanceId != null) {
            query.processInstanceId(processInstanceId);
        }
        if (caseInstanceId != null) {
            query.caseInstanceId(caseInstanceId);
        }
        return query.orderByTaskPriority().desc().orderByTaskCreateTime().asc().list().stream().map(TaskController::view).toList();
    }

    @GetMapping("/{taskId}")
    public TaskView get(@PathVariable String taskId) {
        return view(find(taskId));
    }

    @GetMapping("/{taskId}/variables")
    public Map<String, Object> variables(@PathVariable String taskId) {
        return taskService.getVariables(taskId);
    }

    @GetMapping("/{taskId}/form")
    @Operation(summary = "Form definition (Form engine) with current values")
    public FormInfo form(@PathVariable String taskId) {
        Task task = find(taskId);
        return isCmmn(task) ? cmmnTaskService.getTaskFormModel(taskId) : taskService.getTaskFormModel(taskId);
    }

    @PostMapping("/{taskId}/claim")
    public TaskView claim(@PathVariable String taskId, @RequestParam String userId) {
        Task task = find(taskId);
        if (isCmmn(task)) {
            cmmnTaskService.claim(taskId, userId);
        } else {
            taskService.claim(taskId, userId);
        }
        return get(taskId);
    }

    @PostMapping("/{taskId}/complete")
    @Operation(summary = "Complete with plain variables, e.g. {\"userId\":\"sam\",\"variables\":{\"decision\":\"Approve\"}}")
    public Map<String, Object> complete(@PathVariable String taskId, @RequestBody CompleteTaskRequest request) {
        Task task = find(taskId);
        Map<String, Object> variables = request.variables() != null ? request.variables() : Map.of();
        if (isCmmn(task)) {
            assignIfNeeded(task, request.userId(), true);
            cmmnTaskService.complete(taskId, variables);
        } else {
            assignIfNeeded(task, request.userId(), false);
            taskService.complete(taskId, variables);
        }
        return Map.of("completed", taskId, "name", task.getName());
    }

    @PostMapping("/{taskId}/complete-form")
    @Operation(summary = "Complete through the Form engine (validates required fields and converts types)")
    public Map<String, Object> completeWithForm(@PathVariable String taskId, @RequestBody CompleteTaskRequest request) {
        Task task = find(taskId);
        FormInfo formInfo = form(taskId);
        Map<String, Object> variables = request.variables() != null ? request.variables() : Map.of();
        if (isCmmn(task)) {
            assignIfNeeded(task, request.userId(), true);
            cmmnTaskService.completeTaskWithForm(taskId, formInfo.getId(), request.outcome(), variables);
        } else {
            assignIfNeeded(task, request.userId(), false);
            taskService.completeTaskWithForm(taskId, formInfo.getId(), request.outcome(), variables);
        }
        return Map.of("completed", taskId, "name", task.getName(), "form", formInfo.getKey());
    }

    private void assignIfNeeded(Task task, String userId, boolean cmmn) {
        if (userId == null || task.getAssignee() != null) {
            return;
        }
        if (cmmn) {
            cmmnTaskService.claim(task.getId(), userId);
        } else {
            taskService.claim(task.getId(), userId);
        }
    }

    private Task find(String taskId) {
        Task task = taskService.createTaskQuery().taskId(taskId).singleResult();
        if (task == null) {
            throw new FlowableObjectNotFoundException("Unknown task " + taskId);
        }
        return task;
    }

    private static boolean isCmmn(Task task) {
        return ScopeTypes.CMMN.equals(task.getScopeType());
    }

    private static TaskView view(Task task) {
        return new TaskView(task.getId(), task.getName(), task.getAssignee(), task.getOwner(), task.getPriority(), task.getCreateTime(),
                task.getDueDate(), task.getFormKey(), task.getScopeType() != null ? task.getScopeType() : "bpmn",
                task.getProcessInstanceId(), ScopeTypes.CMMN.equals(task.getScopeType()) ? task.getScopeId() : null,
                task.getTaskDefinitionKey());
    }
}
