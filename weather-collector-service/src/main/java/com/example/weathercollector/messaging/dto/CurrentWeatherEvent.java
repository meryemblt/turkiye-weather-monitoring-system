package com.example.weathercollector.messaging.dto;

import java.time.Instant;
import java.util.UUID;

public record CurrentWeatherEvent(
        UUID eventId,
        String eventType,
        int schemaVersion,
        Instant occurredAt,
        String source,
        CurrentWeatherPayload payload) {
}
