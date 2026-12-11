package com.example.weathercollector.messaging.dto;

import java.time.Instant;
import java.util.UUID;

public record ModelRunDiscoveredEvent(
        UUID eventId,
        Instant runInitialisationTime,
        Instant availableAt,
        Instant safeToFetchAt) {
}
