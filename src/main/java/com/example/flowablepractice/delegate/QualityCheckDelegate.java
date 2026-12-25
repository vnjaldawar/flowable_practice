package com.example.flowablepractice.delegate;

import org.flowable.engine.delegate.BpmnError;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Throws PACKAGING_FAILED once when variable failQualityCheck=true; the error boundary on the sub process catches it.
 */
@Component("qualityCheckDelegate")
public class QualityCheckDelegate implements JavaDelegate {

    private static final Logger LOGGER = LoggerFactory.getLogger(QualityCheckDelegate.class);

    @Override
    public void execute(DelegateExecution execution) {
        if (Boolean.TRUE.equals(execution.getVariable("failQualityCheck"))) {
            execution.setVariable("failQualityCheck", false);
            LOGGER.warn("Quality check failed for order {}", execution.getVariable("orderId"));
            throw new BpmnError("PACKAGING_FAILED", "Package damaged during quality check");
        }
        execution.setVariable("qualityChecked", true);
    }
}
