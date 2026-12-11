package com.example.weathercollector.messaging.dto;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModelRunFetchRequestJsonContractTest {

    private final JacksonJsonMessageConverter converter =
            new JacksonJsonMessageConverter("com.example.weathercollector.messaging.dto");

    @Test
    void requestJsonRoundTripsTheSharedFields() {
        ModelRunFetchRequest request = new ModelRunFetchRequest(
                UUID.fromString("d9f62aa0-220c-4cd7-a117-2111d1693001"),
                Instant.parse("2026-12-11T06:00:00Z"),
                Instant.parse("2026-12-11T06:12:30Z"));

        Message message = converter.toMessage(request, new MessageProperties());
        String json = new String(message.getBody(), java.nio.charset.StandardCharsets.UTF_8);
        ModelRunFetchRequest decoded = (ModelRunFetchRequest) converter.fromMessage(message, ModelRunFetchRequest.class);

        assertThat(json).isEqualTo("{\"requestId\":\"d9f62aa0-220c-4cd7-a117-2111d1693001\","
                + "\"runInitialisationTime\":\"2026-12-11T06:00:00Z\","
                + "\"requestedAt\":\"2026-12-11T06:12:30Z\"}");
        assertThat(decoded).isEqualTo(request);
    }

    @Test
    void rejectsNullRequiredFields() {
        assertThatThrownBy(() -> new ModelRunFetchRequest(null, Instant.EPOCH, Instant.EPOCH))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ModelRunFetchRequest(UUID.randomUUID(), null, Instant.EPOCH))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ModelRunFetchRequest(UUID.randomUUID(), Instant.EPOCH, null))
                .isInstanceOf(NullPointerException.class);
    }
}
