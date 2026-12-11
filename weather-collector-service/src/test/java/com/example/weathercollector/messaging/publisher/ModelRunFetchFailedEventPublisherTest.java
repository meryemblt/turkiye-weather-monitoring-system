package com.example.weathercollector.messaging.publisher;

import com.example.weathercollector.messaging.dto.ModelRunFetchFailedEvent;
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
class ModelRunFetchFailedEventPublisherTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Test
    void publishesPersistentFailureWithExpectedRouteAndCorrelationId() throws Exception {
        ModelRunFetchFailedEvent event = event();
        completeConfirm(true, null);

        new ModelRunFetchFailedEventPublisher(rabbitTemplate).publish(event);

        verify(rabbitTemplate).convertAndSend(eq("weather.events"), eq("model.run.fetch.error"),
                eq(event), any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    @Test
    void rejectsNackAndReturnedMessage() throws Exception {
        ModelRunFetchFailedEventPublisher publisher = new ModelRunFetchFailedEventPublisher(rabbitTemplate);
        completeConfirm(false, null);
        assertThrows(IllegalStateException.class, () -> publisher.publish(event()));

        completeConfirm(true, new ReturnedMessage(new Message(new byte[0], new MessageProperties()),
                312, "NO_ROUTE", "weather.events", "model.run.fetch.error"));
        assertThrows(IllegalStateException.class, () -> publisher.publish(event()));
    }

    @Test
    void reportsConfirmTimeout() throws Exception {
        doAnswer(invocation -> null).when(rabbitTemplate).convertAndSend(
                any(String.class), any(String.class), any(), any(MessagePostProcessor.class),
                any(CorrelationData.class));

        assertThrows(IllegalStateException.class,
                () -> new ModelRunFetchFailedEventPublisher(rabbitTemplate).publish(event()));
    }

    @Test
    void rejectsNullEventWithoutSending() {
        assertThrows(IllegalArgumentException.class,
                () -> new ModelRunFetchFailedEventPublisher(rabbitTemplate).publish(null));
        verifyNoInteractions(rabbitTemplate);
    }

    private void completeConfirm(boolean ack, ReturnedMessage returned) throws Exception {
        doAnswer(invocation -> {
            ModelRunFetchFailedEvent event = invocation.getArgument(2);
            CorrelationData correlationData = invocation.getArgument(4);
            assertEquals(event.eventId().toString(), correlationData.getId());

            Message message = new Message(new byte[0], new MessageProperties());
            MessagePostProcessor postProcessor = invocation.getArgument(3);
            assertEquals(MessageDeliveryMode.PERSISTENT,
                    postProcessor.postProcessMessage(message).getMessageProperties().getDeliveryMode());

            correlationData.getFuture().complete(new CorrelationData.Confirm(ack, ack ? null : "nack"));
            if (returned != null) {
                correlationData.setReturned(returned);
            }
            return null;
        }).when(rabbitTemplate).convertAndSend(any(String.class), any(String.class), any(),
                any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    private ModelRunFetchFailedEvent event() {
        return new ModelRunFetchFailedEvent(UUID.randomUUID(), UUID.randomUUID(),
                Instant.parse("2026-12-11T06:00:00Z"), Instant.now(), "Open-Meteo unavailable");
    }
}
