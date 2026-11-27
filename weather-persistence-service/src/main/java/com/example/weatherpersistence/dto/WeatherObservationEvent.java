package com.example.weatherpersistence.dto;

import java.time.Instant;
import java.util.UUID;

public record WeatherObservationEvent(
        UUID eventId,
        String eventType,
        int schemaVersion,
        Instant occurredAt,
        String source,
        WeatherObservationPayload payload) {
}