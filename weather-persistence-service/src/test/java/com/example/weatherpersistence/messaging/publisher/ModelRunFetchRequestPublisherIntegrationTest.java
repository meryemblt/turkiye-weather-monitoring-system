package com.example.weatherpersistence.messaging.publisher;

import com.example.weatherpersistence.config.RabbitMQConfig;
import com.example.weatherpersistence.dto.ModelRunFetchRequest;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
class ModelRunFetchRequestPublisherIntegrationTest {

    @Autowired
    private ModelRunFetchRequestPublisher publisher;

    @Autowired
    private RabbitAdmin rabbitAdmin;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    @Qualifier("modelRunFetchRequestBinding")
    private Binding modelRunFetchRequestBinding;

    @Test
    void publishesPersistentRequestAndReceivesBrokerConfirm() {
        ModelRunFetchRequest request = request();
        String testQueueName = "model.run.fetch.publisher.test." + UUID.randomUUID();
        Queue testQueue = new Queue(testQueueName, true, false, false);
        Binding testBinding = new Binding(
                testQueueName,
                Binding.DestinationType.QUEUE,
                RabbitMQConfig.WEATHER_EVENTS_EXCHANGE,
                RabbitMQConfig.MODEL_RUN_FETCH_REQUEST_ROUTING_KEY,
                Map.of());
        boolean mainBindingRemoved = false;
        boolean testQueueDeclared = false;

        try {
            rabbitAdmin.removeBinding(modelRunFetchRequestBinding);
            mainBindingRemoved = true;
            rabbitAdmin.declareQueue(testQueue);
            testQueueDeclared = true;
            rabbitAdmin.declareBinding(testBinding);

            publisher.publish(request);

            Message received = rabbitTemplate.receive(testQueueName, 5000);
            assertThat(received).isNotNull();
            assertThat(new String(received.getBody(), StandardCharsets.UTF_8))
                    .contains(request.requestId().toString());
        } finally {
            try {
                if (testQueueDeclared) {
                    rabbitAdmin.deleteQueue(testQueueName);
                }
            } finally {
                if (mainBindingRemoved) {
                    rabbitAdmin.declareBinding(modelRunFetchRequestBinding);
                }
            }
        }
    }

    @Test
    void rejectsUnroutableRequestReturnedByBroker() {
        ModelRunFetchRequest request = request();
        boolean mainBindingRemoved = false;

        try {
            rabbitAdmin.removeBinding(modelRunFetchRequestBinding);
            mainBindingRemoved = true;

            IllegalStateException exception = assertThrows(
                    IllegalStateException.class, () -> publisher.publish(request));

            assertThat(exception.getMessage()).contains("RabbitMQ returned");
        } finally {
            if (mainBindingRemoved) {
                rabbitAdmin.declareBinding(modelRunFetchRequestBinding);
            }
        }
    }

    private ModelRunFetchRequest request() {
        return new ModelRunFetchRequest(
                UUID.randomUUID(),
                Instant.now().minusSeconds(3600),
                Instant.now());
    }
}
