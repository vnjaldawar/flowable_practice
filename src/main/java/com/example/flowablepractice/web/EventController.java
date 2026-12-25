package com.example.flowablepractice.web;

import com.example.flowablepractice.event.CustomerEventChannelAdapter;
import com.example.flowablepractice.web.ApiModels.CustomerRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.runtime.ProcessInstance;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/events")
@Tag(name = "Event Registry", description = "Push events into the inbound 'customerChannel'")
public class EventController {

    private final CustomerEventChannelAdapter customerEventAdapter;
    private final RuntimeService runtimeService;
    private final ObjectMapper objectMapper;

    public EventController(CustomerEventChannelAdapter customerEventAdapter, RuntimeService runtimeService, ObjectMapper objectMapper) {
        this.customerEventAdapter = customerEventAdapter;
        this.runtimeService = runtimeService;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/customers")
    @Operation(summary = "Publish a customerRegistered event; starts the customerRegisteredEvent process")
    public Map<String, Object> customerRegistered(@RequestBody CustomerRequest request) throws JsonProcessingException {
        String customerId = request.customerId() != null ? request.customerId() : UUID.randomUUID().toString();
        String payload = objectMapper.writeValueAsString(Map.of(
                "customerId", customerId,
                "customerName", request.customerName(),
                "segment", request.segment() != null ? request.segment() : "STANDARD"));
        customerEventAdapter.publish(payload);

        ProcessInstance started = runtimeService.createProcessInstanceQuery()
                .processDefinitionKey("customerRegisteredEvent")
                .variableValueEquals("customerId", customerId)
                .singleResult();
        return Map.of("customerId", customerId, "payload", payload,
                "processInstanceId", started != null ? started.getId() : "not started");
    }
}
