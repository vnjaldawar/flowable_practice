package com.example.flowablepractice.delegate;

import org.flowable.common.engine.api.delegate.Expression;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.DelegateHelper;
import org.flowable.engine.delegate.JavaDelegate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Generic "send a notification" delegate. Demonstrates field injection with a singleton Spring bean:
 * fields must be read through DelegateHelper instead of member variables to stay thread-safe.
 */
@Component("notificationDelegate")
public class NotificationDelegate implements JavaDelegate {

    private static final Logger LOGGER = LoggerFactory.getLogger(NotificationDelegate.class);

    @Override
    public void execute(DelegateExecution execution) {
        Expression messageExpression = DelegateHelper.getFieldExpression(execution, "message");
        String message = messageExpression != null ? String.valueOf(messageExpression.getValue(execution)) : "Notification from " + execution.getCurrentActivityId();

        @SuppressWarnings("unchecked")
        List<String> notifications = execution.hasVariable("notifications")
                ? new ArrayList<>((List<String>) execution.getVariable("notifications"))
                : new ArrayList<>();
        notifications.add(message);
        execution.setVariable("notifications", notifications);
        execution.setVariable("lastNotification", message);
        LOGGER.info("[NOTIFY] process={} activity={} message={}", execution.getProcessInstanceId(), execution.getCurrentActivityId(), message);
    }
}
