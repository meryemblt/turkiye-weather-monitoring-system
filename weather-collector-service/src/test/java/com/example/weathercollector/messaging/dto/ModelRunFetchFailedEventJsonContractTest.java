package com.example.weathercollector.messaging.dto;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModelRunFetchFailedEventJsonContractTest {

    @Test
    void serializesExpectedSharedJsonContract() {
        var converter = new JacksonJsonMessageConverter("com.example.weathercollector.messaging.dto");
        ModelRunFetchFailedEvent event = event();

        Message message = converter.toMessage(event, new MessageProperties());
        String json = new String(message.getBody(), StandardCharsets.UTF_8);
        ModelRunFetchFailedEvent decoded = (ModelRunFetchFailedEvent)
                converter.fromMessage(message, ModelRunFetchFailedEvent.class);

        assertThat(json).isEqualTo("{\"eventId\":\"0a3fa8e0-951e-4f60-a654-208b3cedca40\","
                + "\"requestId\":\"d9f62aa0-220c-4cd7-a117-2111d1693001\","
                + "\"runInitialisationTime\":\"2026-12-11T06:00:00Z\","
                + "\"occurredAt\":\"2026-12-11T06:18:00Z\","
                + "\"errorMessage\":\"Open-Meteo unavailable\"}");
        assertThat(decoded).isEqualTo(event);
    }

    @Test
    void requiresAllFields() {
        assertThatThrownBy(() -> new ModelRunFetchFailedEvent(null, UUID.randomUUID(), Instant.EPOCH,
                Instant.EPOCH, "failure")).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ModelRunFetchFailedEvent(UUID.randomUUID(), null, Instant.EPOCH,
                Instant.EPOCH, "failure")).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ModelRunFetchFailedEvent(UUID.randomUUID(), UUID.randomUUID(), null,
                Instant.EPOCH, "failure")).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ModelRunFetchFailedEvent(UUID.randomUUID(), UUID.randomUUID(), Instant.EPOCH,
                null, "failure")).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ModelRunFetchFailedEvent(UUID.randomUUID(), UUID.randomUUID(), Instant.EPOCH,
                Instant.EPOCH, null)).isInstanceOf(NullPointerException.class);
    }

    private ModelRunFetchFailedEvent event() {
        return new ModelRunFetchFailedEvent(
                UUID.fromString("0a3fa8e0-951e-4f60-a654-208b3cedca40"),
                UUID.fromString("d9f62aa0-220c-4cd7-a117-2111d1693001"),
                Instant.parse("2026-12-11T06:00:00Z"),
                Instant.parse("2026-12-11T06:18:00Z"),
                "Open-Meteo unavailable");
    }
}
