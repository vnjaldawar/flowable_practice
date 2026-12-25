package com.example.flowablepractice.listener;

import org.flowable.common.engine.api.delegate.event.FlowableEngineEventType;
import org.flowable.common.engine.api.delegate.event.FlowableEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEventListener;
import org.flowable.common.engine.api.delegate.event.FlowableEntityEvent;
import org.flowable.common.engine.api.delegate.event.FlowableExceptionEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Global engine event listener (registered in FlowableEngineConfig).
 */
@Component
public class GlobalEventLogger implements FlowableEventListener {

    private static final Logger LOGGER = LoggerFactory.getLogger(GlobalEventLogger.class);

    private static final Set<FlowableEngineEventType> INTERESTING = Set.of(
            FlowableEngineEventType.PROCESS_STARTED,
            FlowableEngineEventType.PROCESS_COMPLETED,
            FlowableEngineEventType.PROCESS_COMPLETED_WITH_ERROR_END_EVENT,
            FlowableEngineEventType.PROCESS_CANCELLED,
            FlowableEngineEventType.TASK_CREATED,
            FlowableEngineEventType.TASK_COMPLETED,
            FlowableEngineEventType.TIMER_FIRED,
            FlowableEngineEventType.JOB_EXECUTION_FAILURE,
            FlowableEngineEventType.JOB_MOVED_TO_DEADLETTER);

    @Override
    public void onEvent(FlowableEvent event) {
        if (event.getType() instanceof FlowableEngineEventType type && INTERESTING.contains(type)) {
            if (event instanceof FlowableExceptionEvent exceptionEvent) {
                LOGGER.warn("[ENGINE EVENT] {} - {}", type, exceptionEvent.getCause() != null ? exceptionEvent.getCause().getMessage() : "");
            } else if (event instanceof FlowableEntityEvent entityEvent) {
                LOGGER.info("[ENGINE EVENT] {} - {}", type, entityEvent.getEntity());
            } else {
                LOGGER.info("[ENGINE EVENT] {}", type);
            }
        }
    }

    @Override
    public boolean isFailOnException() {
        return false;
    }

    @Override
    public boolean isFireOnTransactionLifecycleEvent() {
        return false;
    }

    @Override
    public String getOnTransaction() {
        return null;
    }
}
