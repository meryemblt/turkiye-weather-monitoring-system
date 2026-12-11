package com.example.weatherpersistence.messaging.publisher;

import com.example.weatherpersistence.config.RabbitMQConfig;
import com.example.weatherpersistence.dto.ModelRunFetchRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class ModelRunFetchRequestPublisherTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    private ModelRunFetchRequestPublisher publisher() {
        return new ModelRunFetchRequestPublisher(rabbitTemplate);
    }

    @Test
    void publishesPersistentRequestWithExpectedRouteAndCorrelationId() throws Exception {
        ModelRunFetchRequest request = request();
        completeConfirm(true, null);

        publisher().publish(request);

        verify(rabbitTemplate).convertAndSend(
                eq(RabbitMQConfig.WEATHER_EVENTS_EXCHANGE),
                eq(RabbitMQConfig.MODEL_RUN_FETCH_REQUEST_ROUTING_KEY),
                eq(request), any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    @Test
    void rejectsNack() throws Exception {
        completeConfirm(false, null);

        assertThrows(IllegalStateException.class, () -> publisher().publish(request()));
    }

    @Test
    void rejectsReturnedMessage() throws Exception {
        ReturnedMessage returned = new ReturnedMessage(
                new Message(new byte[0], new MessageProperties()),
                312, "NO_ROUTE", RabbitMQConfig.WEATHER_EVENTS_EXCHANGE,
                RabbitMQConfig.MODEL_RUN_FETCH_REQUEST_ROUTING_KEY);
        completeConfirm(true, returned);

        assertThrows(IllegalStateException.class, () -> publisher().publish(request()));
    }

    @Test
    void reportsConfirmTimeout() throws Exception {
        doAnswer(invocation -> null).when(rabbitTemplate).convertAndSend(
                any(String.class), any(String.class), any(), any(MessagePostProcessor.class),
                any(CorrelationData.class));

        assertThrows(IllegalStateException.class, () -> publisher().publish(request()));
    }

    @Test
    void rejectsInvalidRequestWithoutSending() {
        assertThrows(IllegalArgumentException.class, () -> publisher().publish(null));
        verifyNoInteractions(rabbitTemplate);
    }

    private void completeConfirm(boolean ack, ReturnedMessage returned) throws Exception {
        doAnswer(invocation -> {
            ModelRunFetchRequest request = invocation.getArgument(2);
            CorrelationData correlationData = invocation.getArgument(4);
            assertEquals(request.requestId().toString(), correlationData.getId());

            Message message = new Message(new byte[0], new MessageProperties());
            MessagePostProcessor postProcessor = invocation.getArgument(3);
            assertEquals(MessageDeliveryMode.PERSISTENT,
                    postProcessor.postProcessMessage(message).getMessageProperties().getDeliveryMode());

            correlationData.getFuture().complete(new CorrelationData.Confirm(ack, ack ? null : "nack"));
            if (returned != null) {
                correlationData.setReturned(returned);
            }
            return null;
        }).when(rabbitTemplate).convertAndSend(
                any(String.class), any(String.class), any(), any(MessagePostProcessor.class),
                any(CorrelationData.class));
    }

    private ModelRunFetchRequest request() {
        return new ModelRunFetchRequest(
                UUID.randomUUID(), Instant.parse("2026-12-11T06:00:00Z"), Instant.now());
    }
}
