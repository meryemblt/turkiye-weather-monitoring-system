package com.example.weathercollector.messaging.publisher;

import com.example.weathercollector.messaging.dto.ModelRunDiscoveredEvent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
public class ModelRunEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(ModelRunEventPublisher.class);

    private static final String EXCHANGE = "weather.events";
    private static final String ROUTING_KEY = "model.run.discovered";

    private static final int CONFIRM_TIMEOUT_SECONDS = 10;

    private final RabbitTemplate rabbitTemplate;

    public ModelRunEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publish(ModelRunDiscoveredEvent event) {

        if (event == null || event.eventId() == null) {
            throw new IllegalArgumentException("Model run event and event ID cannot be null.");
        }

        CorrelationData correlationData = new CorrelationData(event.eventId().toString());

        MessagePostProcessor messagePostProcessor = message -> {
            message.getMessageProperties()
                    .setDeliveryMode(MessageDeliveryMode.PERSISTENT);

            return message;
        };

        // 1. Publish JSON message
        rabbitTemplate.convertAndSend(
                EXCHANGE,
                ROUTING_KEY,
                event,
                messagePostProcessor,
                correlationData);

        // 2. Wait for RabbitMQ publisher confirmation
        try {

            var confirm = correlationData.getFuture()
                    .get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);

            // Check whether the message was returned
            if (correlationData.getReturned() != null) {
                throw new IllegalStateException(
                        "RabbitMQ returned the model run event: " + correlationData.getReturned());
            }

            // Check broker acknowledgement
            if (!confirm.isAck()) {
                throw new IllegalStateException(
                        "RabbitMQ rejected the model run event: " + confirm.getReason());
            }

            log.info(
                    "Model run event published successfully. Event ID: {}, Model: {}, Run: {}",
                    event.eventId(),
                    event.modelName(),
                    event.runInitialisationTime());

        } catch (InterruptedException ex) {

            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for RabbitMQ confirmation.", ex);

        } catch (ExecutionException | TimeoutException ex) {
            throw new IllegalStateException("RabbitMQ publisher confirmation failed. Event ID: " + event.eventId(), ex);
        }
    }
}