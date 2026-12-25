package com.example.flowablepractice.delegate;

import org.flowable.common.engine.api.delegate.Expression;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Plain class delegate (flowable:class) - Flowable instantiates it, so it is not a Spring bean.
 * Fields declared in BPMN (flowable:field) are injected into the member variable by name.
 */
public class BackgroundCheckDelegate implements JavaDelegate {

    private static final Logger LOGGER = LoggerFactory.getLogger(BackgroundCheckDelegate.class);

    private Expression agency;

    @Override
    public void execute(DelegateExecution execution) {
        String agencyName = agency != null ? String.valueOf(agency.getValue(execution)) : "default-agency";
        execution.setVariable("backgroundCheckAgency", agencyName);
        execution.setVariable("backgroundCheckPassed", true);
        LOGGER.info("Background check for {} done by {}", execution.getVariable("applicantName"), agencyName);
    }
}
