package com.example.flowablepractice.delegate;

import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component("fraudCheckDelegate")
public class FraudCheckDelegate implements JavaDelegate {

    private static final Logger LOGGER = LoggerFactory.getLogger(FraudCheckDelegate.class);

    @Override
    public void execute(DelegateExecution execution) {
        String applicant = String.valueOf(execution.getVariable("applicantName"));
        int fraudScore = Math.abs(applicant.hashCode()) % 100;
        execution.setVariable("fraudScore", fraudScore);
        execution.setVariable("fraudSuspected", fraudScore > 90);
        LOGGER.info("Fraud check for {} -> score {}", applicant, fraudScore);
    }
}
