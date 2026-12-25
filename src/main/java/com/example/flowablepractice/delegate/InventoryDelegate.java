package com.example.flowablepractice.delegate;

import org.flowable.engine.delegate.DelegateExecution;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * POJO bean whose methods are called through method expressions, e.g. ${inventoryService.reserve(execution)}.
 * The release method is used as a BPMN compensation handler.
 */
@Component("inventoryService")
public class InventoryDelegate {

    private static final Logger LOGGER = LoggerFactory.getLogger(InventoryDelegate.class);

    public void reserve(DelegateExecution execution) {
        execution.setVariable("inventoryReserved", true);
        LOGGER.info("Inventory reserved for order {}", execution.getVariable("orderId"));
    }

    public void release(DelegateExecution execution) {
        execution.setVariable("inventoryReserved", false);
        execution.setVariable("inventoryReleased", true);
        LOGGER.info("COMPENSATION: inventory released for order {}", execution.getVariable("orderId"));
    }
}
