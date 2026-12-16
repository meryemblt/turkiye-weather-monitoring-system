package com.example.weatherpersistence.consumer;

import com.example.weatherpersistence.config.RabbitMQConfig;
import com.example.weatherpersistence.dto.ModelRunFetchFailedEvent;
import com.example.weatherpersistence.service.ModelRunIngestionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class ModelRunFetchFailedMessageConsumer {

    private static final Logger log = LoggerFactory.getLogger(ModelRunFetchFailedMessageConsumer.class);

    private final ModelRunIngestionService service;

    public ModelRunFetchFailedMessageConsumer(ModelRunIngestionService service) {
        this.service = service;
    }

    @RabbitListener(queues = RabbitMQConfig.MODEL_RUN_FETCH_ERROR_QUEUE)
    public void consume(ModelRunFetchFailedEvent event) {
        validate(event);

        boolean failureAccepted = service.handleFetchFailed(event);
        if (failureAccepted) {
            log.warn("Model run fetch failure accepted; retry scheduled or run marked FAILED. Event ID: {}, Request ID: {}, Run: {}",
                    event.eventId(), event.requestId(), event.runInitialisationTime());
        } else {
            log.info("Stale or duplicate model run fetch failure ignored. Event ID: {}, Request ID: {}, Run: {}",
                    event.eventId(), event.requestId(), event.runInitialisationTime());
        }
    }

    private void validate(ModelRunFetchFailedEvent event) {
        if (event == null || event.eventId() == null || event.requestId() == null
                || event.runInitialisationTime() == null || event.occurredAt() == null
                || event.errorMessage() == null || event.errorMessage().isBlank()) {
            throw new IllegalArgumentException("Invalid model run fetch failure event.");
        }
    }
}
