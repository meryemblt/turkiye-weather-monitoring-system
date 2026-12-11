package com.example.weathercollector.messaging.dto;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record ForecastWeatherEvent(
        UUID eventId,
        String eventType,
        int schemaVersion,
        Instant occurredAt,
        String source,
        UUID requestId,
        Instant runInitialisationTime,
        ForecastWeatherPayload payload) {

    public ForecastWeatherEvent {
        Objects.requireNonNull(requestId, "requestId cannot be null");
        Objects.requireNonNull(runInitialisationTime, "runInitialisationTime cannot be null");
    }
}
