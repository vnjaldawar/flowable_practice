package com.example.flowablepractice.config;

import com.example.flowablepractice.listener.GlobalEventLogger;
import org.flowable.spring.SpringProcessEngineConfiguration;
import org.flowable.spring.boot.EngineConfigurationConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

/**
 * Engine-level customisation. The global event listener is registered only in this application's
 * engine, so the Flowable UI container (which shares the database) never needs these classes.
 */
@Configuration
public class FlowableEngineConfig {

    @Bean
    public EngineConfigurationConfigurer<SpringProcessEngineConfiguration> processEngineCustomizer(GlobalEventLogger globalEventLogger) {
        return configuration -> {
            List<org.flowable.common.engine.api.delegate.event.FlowableEventListener> listeners =
                    configuration.getEventListeners() == null ? new ArrayList<>() : new ArrayList<>(configuration.getEventListeners());
            listeners.add(globalEventLogger);
            configuration.setEventListeners(listeners);
            configuration.setCreateDiagramOnDeploy(true);
        };
    }
}
