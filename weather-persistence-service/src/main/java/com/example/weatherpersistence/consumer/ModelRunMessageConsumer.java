package com.example.weatherpersistence.consumer;

import com.example.weatherpersistence.config.RabbitMQConfig;
import com.example.weatherpersistence.dto.ModelRunDiscoveredEvent;
import com.example.weatherpersistence.service.ModelRunIngestionService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class ModelRunMessageConsumer {

    private static final Logger log = LoggerFactory.getLogger(ModelRunMessageConsumer.class);

    private final ModelRunIngestionService ingestionService;

    public ModelRunMessageConsumer(
            ModelRunIngestionService ingestionService) {

        this.ingestionService = ingestionService;
    }

    @RabbitListener(queues = RabbitMQConfig.MODEL_RUN_INGESTION_QUEUE)
    public void consume(ModelRunDiscoveredEvent event) {

        if (event == null ||
                event.eventId() == null ||
                event.modelName() == null ||
                event.modelName().isBlank() ||
                event.runInitialisationTime() == null ||
                event.availableAt() == null ||
                event.safeToFetchAt() == null) {

            throw new IllegalArgumentException("Invalid model run discovered event.");
        }

        if (event.availableAt().isBefore(event.runInitialisationTime())
                || event.safeToFetchAt().isBefore(event.availableAt())) {

            throw new IllegalArgumentException("Invalid model run time information.");
        }

        boolean registered = ingestionService.registerDiscoveredRun(event);

        if (registered) {
            log.info("Model run registered successfully. Model: {}, Run: {}, Event ID: {}",
                    event.modelName(),
                    event.runInitialisationTime(),
                    event.eventId());
        } else {
            log.warn(
                    "Duplicate model run ignored. Model: {}, Run: {}",
                    event.modelName(),
                    event.runInitialisationTime());
        }
    }
}