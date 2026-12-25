package com.example.flowablepractice.delegate;

import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Simulates an unreliable external system. With simulateCarrierOutage=true the job fails,
 * is retried (R3/PT10S) and finally ends up as a dead-letter job you can inspect and retry.
 */
@Component("carrierDelegate")
public class CarrierDelegate implements JavaDelegate {

    private static final Logger LOGGER = LoggerFactory.getLogger(CarrierDelegate.class);

    @Override
    public void execute(DelegateExecution execution) {
        if (Boolean.TRUE.equals(execution.getVariable("simulateCarrierOutage"))) {
            throw new IllegalStateException("Carrier API unavailable (simulated outage)");
        }
        String trackingNumber = "TRK-" + execution.getVariable("orderId");
        execution.setVariable("trackingNumber", trackingNumber);
        LOGGER.info("Shipment booked, tracking number {}", trackingNumber);
    }
}
