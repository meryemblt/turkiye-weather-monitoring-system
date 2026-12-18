package com.example.weathercollector.messaging.publisher;

import com.example.weathercollector.messaging.dto.CurrentWeatherEvent;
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
public class CurrentWeatherEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(CurrentWeatherEventPublisher.class);
    private static final String EXCHANGE = "weather.events";
    private static final String ROUTING_KEY = "weather.current.created";
    private static final int CONFIRM_TIMEOUT_SECONDS = 10;

    private final RabbitTemplate rabbitTemplate;

    public CurrentWeatherEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publish(CurrentWeatherEvent event) {
        if (event == null || event.eventId() == null
                || !"weather.current.created".equals(event.eventType())) {
            throw new IllegalArgumentException("Invalid current weather event or event ID.");
        }

        CorrelationData correlationData = new CorrelationData(event.eventId().toString());
        MessagePostProcessor persistent = message -> {
            message.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            return message;
        };

        rabbitTemplate.convertAndSend(EXCHANGE, ROUTING_KEY, event, persistent, correlationData);

        try {
            var confirm = correlationData.getFuture().get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (correlationData.getReturned() != null) {
                throw new IllegalStateException("RabbitMQ returned the current weather event: "
                        + correlationData.getReturned());
            }
            if (!confirm.isAck()) {
                throw new IllegalStateException("RabbitMQ rejected the current weather event: "
                        + confirm.getReason());
            }
            log.debug("Current weather event published. Event ID: {}", event.eventId());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for RabbitMQ confirmation.", ex);
        } catch (ExecutionException | TimeoutException ex) {
            throw new IllegalStateException(
                    "RabbitMQ publisher confirmation failed. Event ID: " + event.eventId(), ex);
        }
    }
}
