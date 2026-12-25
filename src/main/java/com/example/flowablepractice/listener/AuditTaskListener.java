package com.example.flowablepractice.listener;

import org.flowable.task.service.delegate.DelegateTask;
import org.flowable.engine.delegate.TaskListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Task listener (event="create"): raises priority for big loans and records when the task was created.
 */
@Component("auditTaskListener")
public class AuditTaskListener implements TaskListener {

    private static final Logger LOGGER = LoggerFactory.getLogger(AuditTaskListener.class);

    @Override
    public void notify(DelegateTask task) {
        Object amount = task.getVariable("loanAmount");
        if (amount instanceof Number number && number.longValue() > 100_000) {
            task.setPriority(80);
        }
        task.setVariableLocal("createdByListener", true);
        LOGGER.info("[TASK {}] '{}' id={} candidates={}", task.getEventName(), task.getName(), task.getId(), task.getCandidates());
    }
}
