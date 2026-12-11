package com.example.weatherpersistence.messaging.publisher;

import com.example.weatherpersistence.config.RabbitMQConfig;
import com.example.weatherpersistence.dto.ModelRunFetchRequest;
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
public class ModelRunFetchRequestPublisher {

    private static final Logger log = LoggerFactory.getLogger(ModelRunFetchRequestPublisher.class);
    private static final int CONFIRM_TIMEOUT_SECONDS = 10;

    private final RabbitTemplate rabbitTemplate;

    public ModelRunFetchRequestPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publish(ModelRunFetchRequest request) {
        if (request == null || request.requestId() == null
                || request.runInitialisationTime() == null || request.requestedAt() == null) {
            throw new IllegalArgumentException("Invalid model run fetch request.");
        }

        CorrelationData correlationData = new CorrelationData(request.requestId().toString());
        MessagePostProcessor persistent = message -> {
            message.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            return message;
        };

        rabbitTemplate.convertAndSend(
                RabbitMQConfig.WEATHER_EVENTS_EXCHANGE,
                RabbitMQConfig.MODEL_RUN_FETCH_REQUEST_ROUTING_KEY,
                request,
                persistent,
                correlationData);

        try {
            var confirm = correlationData.getFuture().get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (correlationData.getReturned() != null) {
                throw new IllegalStateException("RabbitMQ returned the model run fetch request: "
                        + correlationData.getReturned());
            }
            if (!confirm.isAck()) {
                throw new IllegalStateException("RabbitMQ rejected the model run fetch request: "
                        + confirm.getReason());
            }

            log.info("Model run fetch request published. Request ID: {}, Run: {}",
                    request.requestId(), request.runInitialisationTime());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for RabbitMQ confirmation.", ex);
        } catch (ExecutionException | TimeoutException ex) {
            throw new IllegalStateException("RabbitMQ publisher confirmation failed. Request ID: "
                    + request.requestId(), ex);
        }
    }
}
