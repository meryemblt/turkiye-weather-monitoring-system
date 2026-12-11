package com.example.weathercollector.messaging.publisher;

import com.example.weathercollector.messaging.dto.CurrentWeatherEvent;
import com.example.weathercollector.messaging.dto.CurrentWeatherPayload;
import com.example.weathercollector.messaging.dto.ForecastWeatherEvent;
import com.example.weathercollector.messaging.dto.ForecastWeatherPayload;
import com.example.weathercollector.messaging.dto.ProvinceInfo;
import com.example.weathercollector.messaging.dto.WeatherRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class WeatherEventPublishersTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Test
    void currentPublisherUsesExpectedRoutePersistentDeliveryAndEventCorrelationId() throws Exception {
        CurrentWeatherEvent event = currentEvent();
        stubConfirm(true, null);

        new CurrentWeatherEventPublisher(rabbitTemplate).publish(event);

        verify(rabbitTemplate).convertAndSend(eq("weather.events"), eq("weather.current.created"),
                eq(event), any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    @Test
    void currentPublisherRejectsNackAndReturnedMessage() throws Exception {
        CurrentWeatherEventPublisher publisher = new CurrentWeatherEventPublisher(rabbitTemplate);
        stubConfirm(false, null);
        assertThrows(IllegalStateException.class, () -> publisher.publish(currentEvent()));

        stubConfirm(true, new ReturnedMessage(new Message(new byte[0], new MessageProperties()),
                312, "NO_ROUTE", "weather.events", "weather.current.created"));
        assertThrows(IllegalStateException.class, () -> publisher.publish(currentEvent()));
    }

    @Test
    void currentPublisherRejectsInvalidEventsWithoutSending() {
        CurrentWeatherEventPublisher publisher = new CurrentWeatherEventPublisher(rabbitTemplate);
        assertThrows(IllegalArgumentException.class, () -> publisher.publish(null));
        assertThrows(IllegalArgumentException.class, () -> publisher.publish(
                new CurrentWeatherEvent(null, "weather.current.created", 1, Instant.now(), "test", null)));
        assertThrows(IllegalArgumentException.class, () -> publisher.publish(
                new CurrentWeatherEvent(UUID.randomUUID(), "weather.observation.created", 1,
                        Instant.now(), "test", null)));
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void forecastPublisherUsesExpectedRoutePersistentDeliveryAndEventCorrelationId() throws Exception {
        ForecastWeatherEvent event = forecastEvent();
        stubConfirm(true, null);

        new ForecastWeatherEventPublisher(rabbitTemplate).publish(event);

        verify(rabbitTemplate).convertAndSend(eq("weather.events"), eq("weather.forecast.created"),
                eq(event), any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    @Test
    void forecastPublisherRejectsNackAndReturnedMessage() throws Exception {
        ForecastWeatherEventPublisher publisher = new ForecastWeatherEventPublisher(rabbitTemplate);
        stubConfirm(false, null);
        assertThrows(IllegalStateException.class, () -> publisher.publish(forecastEvent()));

        stubConfirm(true, new ReturnedMessage(new Message(new byte[0], new MessageProperties()),
                312, "NO_ROUTE", "weather.events", "weather.forecast.created"));
        assertThrows(IllegalStateException.class, () -> publisher.publish(forecastEvent()));
    }

    @Test
    void forecastPublisherRejectsInvalidEventsWithoutSending() {
        ForecastWeatherEventPublisher publisher = new ForecastWeatherEventPublisher(rabbitTemplate);
        assertThrows(IllegalArgumentException.class, () -> publisher.publish(null));
        assertThrows(IllegalArgumentException.class, () -> publisher.publish(
                new ForecastWeatherEvent(null, "weather.forecast.created", 1, Instant.now(), "test",
                        UUID.randomUUID(), Instant.now(), null)));
        assertThrows(IllegalArgumentException.class, () -> publisher.publish(
                new ForecastWeatherEvent(UUID.randomUUID(), "weather.observation.created", 1,
                        Instant.now(), "test", UUID.randomUUID(), Instant.now(), null)));
        verifyNoInteractions(rabbitTemplate);
    }

    private void stubConfirm(boolean ack, ReturnedMessage returned) throws Exception {
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(4);
            Object event = invocation.getArgument(2);
            UUID eventId = event instanceof CurrentWeatherEvent current
                    ? current.eventId()
                    : ((ForecastWeatherEvent) event).eventId();
            assertEquals(eventId.toString(), correlation.getId());

            Message message = new Message(new byte[0], new MessageProperties());
            MessagePostProcessor postProcessor = invocation.getArgument(3);
            assertEquals(MessageDeliveryMode.PERSISTENT,
                    postProcessor.postProcessMessage(message).getMessageProperties().getDeliveryMode());

            correlation.getFuture().complete(new CorrelationData.Confirm(ack, ack ? null : "nack"));
            if (returned != null) {
                correlation.setReturned(returned);
            }
            return null;
        }).when(rabbitTemplate).convertAndSend(any(String.class), any(String.class), any(),
                any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    private CurrentWeatherEvent currentEvent() {
        return new CurrentWeatherEvent(UUID.randomUUID(), "weather.current.created", 1, Instant.now(), "collector",
                new CurrentWeatherPayload(province(), 39.9, 32.8, 900.0, 1.0, "Europe/Istanbul", "GMT+3", 10800,
                        weatherRecord(), Map.of()));
    }

    private ForecastWeatherEvent forecastEvent() {
        return new ForecastWeatherEvent(UUID.randomUUID(), "weather.forecast.created", 1, Instant.now(), "collector",
                UUID.randomUUID(),
                Instant.parse("2026-12-11T06:00:00Z"),
                new ForecastWeatherPayload(province(), 39.9, 32.8, 900.0, 1.0, "Europe/Istanbul", "GMT+3", 10800,
                        List.of(weatherRecord()), Map.of()));
    }

    private ProvinceInfo province() {
        return new ProvinceInfo(6, "Ankara", 39.9, 32.8);
    }

    private WeatherRecord weatherRecord() {
        return new WeatherRecord("2026-12-11T09:00", 900, 18.0, 60.0, 17.0,
                0.0, 0.0, 0.0, 2, 20.0, 1010.0, 5.0, 180.0, 8.0);
    }
}
