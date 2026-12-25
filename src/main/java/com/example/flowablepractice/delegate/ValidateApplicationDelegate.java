package com.example.flowablepractice.delegate;

import com.example.flowablepractice.config.AppProperties;
import org.flowable.engine.delegate.BpmnError;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Spring bean delegate (used via flowable:delegateExpression). Throws a BPMN error that is caught by an error boundary event.
 */
@Component("validateApplicationDelegate")
public class ValidateApplicationDelegate implements JavaDelegate {

    private static final Logger LOGGER = LoggerFactory.getLogger(ValidateApplicationDelegate.class);
    static final long MAX_LOAN_AMOUNT = 1_000_000L;

    private final AppProperties appProperties;

    public ValidateApplicationDelegate(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    @Override
    public void execute(DelegateExecution execution) {
        Object rawAmount = execution.getVariable("loanAmount");
        String applicantName = (String) execution.getVariable("applicantName");
        long amount = rawAmount instanceof Number number ? number.longValue() : Long.parseLong(String.valueOf(rawAmount));

        if (applicantName == null || applicantName.isBlank() || amount <= 0 || amount > MAX_LOAN_AMOUNT) {
            String reason = "Invalid application: applicant='%s', amount=%d (allowed 1..%d)".formatted(applicantName, amount, MAX_LOAN_AMOUNT);
            LOGGER.warn(reason);
            execution.setVariable("rejectionReason", reason);
            throw new BpmnError("INVALID_APPLICATION", reason);
        }

        execution.setVariable("loanAmount", amount);
        execution.setVariable("creditBureauRequestUrl",
                appProperties.getCreditBureauUrl() + "?applicant=" + URLEncoder.encode(applicantName, StandardCharsets.UTF_8));
        LOGGER.info("Loan application for {} ({}) is valid", applicantName, amount);
    }
}
