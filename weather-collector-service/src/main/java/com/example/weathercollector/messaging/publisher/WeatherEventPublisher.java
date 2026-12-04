package com.example.weathercollector.messaging.publisher;

import com.example.weathercollector.messaging.dto.WeatherObservationEvent;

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
public class WeatherEventPublisher {

        private static final Logger log = LoggerFactory.getLogger(WeatherEventPublisher.class);

        private static final String EXCHANGE = "weather.events";

        private static final String ROUTING_KEY = "weather.observation.created";

        private static final int CONFIRM_TIMEOUT_SECONDS = 10;

        private final RabbitTemplate rabbitTemplate;

        public WeatherEventPublisher(RabbitTemplate rabbitTemplate) {
                this.rabbitTemplate = rabbitTemplate;
        }

        public void publish(WeatherObservationEvent event) {

                if (event == null || event.eventId() == null) {
                        throw new IllegalArgumentException("Weather event and event ID cannot be null.");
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
                                                "RabbitMQ returned the message: "
                                                                + correlationData.getReturned());
                        }

                        // Check broker acknowledgement
                        if (!confirm.isAck()) {
                                throw new IllegalStateException(
                                                "RabbitMQ rejected the message: "
                                                                + confirm.getReason());
                        }

                        log.info(
                                        "Weather event published successfully. Event ID: {}, Province: {}",
                                        event.eventId(),
                                        event.payload().province().name());

                } catch (InterruptedException ex) {

                        Thread.currentThread().interrupt();

                        throw new IllegalStateException(
                                        "Interrupted while waiting for RabbitMQ confirmation.",
                                        ex);

                } catch (ExecutionException | TimeoutException ex) {

                        throw new IllegalStateException(
                                        "RabbitMQ publisher confirmation failed. Event ID: "
                                                        + event.eventId(),
                                        ex);
                }
        }
}