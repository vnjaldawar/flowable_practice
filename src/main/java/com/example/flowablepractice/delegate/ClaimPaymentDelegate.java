package com.example.flowablepractice.delegate;

import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component("claimPaymentDelegate")
public class ClaimPaymentDelegate implements JavaDelegate {

    private static final Logger LOGGER = LoggerFactory.getLogger(ClaimPaymentDelegate.class);

    @Override
    public void execute(DelegateExecution execution) {
        String reference = "PAY-" + execution.getProcessInstanceId();
        execution.setVariable("paymentReference", reference);
        LOGGER.info("Claim {} paid: amount={} reference={}", execution.getVariable("claimId"), execution.getVariable("claimAmount"), reference);
    }
}
