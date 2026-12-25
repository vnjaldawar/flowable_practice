package com.example.flowablepractice.event;

import org.flowable.eventregistry.api.EventRegistry;
import org.flowable.eventregistry.api.InboundEventChannelAdapter;
import org.flowable.eventregistry.model.InboundChannelModel;
import org.springframework.stereotype.Component;

/**
 * Custom inbound channel adapter for the Event Registry (channel type "expression").
 * In production this would be a Kafka/JMS/RabbitMQ channel; here events are pushed through REST.
 */
@Component("customerEventAdapter")
public class CustomerEventChannelAdapter implements InboundEventChannelAdapter {

    private InboundChannelModel inboundChannelModel;
    private EventRegistry eventRegistry;

    @Override
    public void setInboundChannelModel(InboundChannelModel inboundChannelModel) {
        this.inboundChannelModel = inboundChannelModel;
    }

    @Override
    public void setEventRegistry(EventRegistry eventRegistry) {
        this.eventRegistry = eventRegistry;
    }

    public void publish(String jsonPayload) {
        if (eventRegistry == null || inboundChannelModel == null) {
            throw new IllegalStateException("Channel 'customerChannel' is not registered yet");
        }
        eventRegistry.eventReceived(inboundChannelModel, jsonPayload);
    }
}
