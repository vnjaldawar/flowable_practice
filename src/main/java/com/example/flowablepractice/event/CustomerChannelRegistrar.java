package com.example.flowablepractice.event;

import org.flowable.eventregistry.api.ChannelModelProcessor;
import org.flowable.eventregistry.impl.EventRegistryEngine;
import org.flowable.eventregistry.impl.EventRegistryEngineConfiguration;
import org.flowable.eventregistry.json.converter.ChannelJsonConverter;
import org.flowable.eventregistry.model.ChannelModel;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Registers channels/customerChannel.channel with the running Event Registry without deploying it to the database.
 * A deployed channel definition would also be loaded by the Flowable UI container, which shares the database but
 * cannot resolve ${customerEventAdapter} and would fail to start.
 */
@Component
public class CustomerChannelRegistrar implements ApplicationRunner {

    private final EventRegistryEngine eventRegistryEngine;

    public CustomerChannelRegistrar(EventRegistryEngine eventRegistryEngine) {
        this.eventRegistryEngine = eventRegistryEngine;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        String json = StreamUtils.copyToString(new ClassPathResource("channels/customerChannel.channel").getInputStream(), StandardCharsets.UTF_8);
        ChannelModel channelModel = new ChannelJsonConverter().convertToChannelModel(json);
        EventRegistryEngineConfiguration configuration = eventRegistryEngine.getEventRegistryEngineConfiguration();
        for (ChannelModelProcessor processor : configuration.getChannelModelProcessors()) {
            if (processor.canProcess(channelModel)) {
                processor.registerChannelModel(channelModel, null, configuration.getEventRegistry(),
                        eventRegistryEngine.getEventRepositoryService(), false);
            }
        }
    }
}
