package com.example.flowablepractice.delegate;

import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Executed once per element of the multi-instance collection; "item" and "loopCounter" are local variables.
 */
@Component("orderItemDelegate")
public class OrderItemDelegate implements JavaDelegate {

    private static final Logger LOGGER = LoggerFactory.getLogger(OrderItemDelegate.class);

    @Override
    public void execute(DelegateExecution execution) {
        Object item = execution.getVariable("item");
        Object index = execution.getVariable("loopCounter");
        execution.setVariableLocal("itemStatus", "PICKED");
        LOGGER.info("Picked item #{} '{}' for order {}", index, item, execution.getVariable("orderId"));
    }
}
