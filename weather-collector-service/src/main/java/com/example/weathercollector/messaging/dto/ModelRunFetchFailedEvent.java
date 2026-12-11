package com.example.weathercollector.messaging.dto;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record ModelRunFetchFailedEvent(
        UUID eventId,
        UUID requestId,
        Instant runInitialisationTime,
        Instant occurredAt,
        String errorMessage) {

    public ModelRunFetchFailedEvent {
        Objects.requireNonNull(eventId, "eventId cannot be null");
        Objects.requireNonNull(requestId, "requestId cannot be null");
        Objects.requireNonNull(runInitialisationTime, "runInitialisationTime cannot be null");
        Objects.requireNonNull(occurredAt, "occurredAt cannot be null");
        Objects.requireNonNull(errorMessage, "errorMessage cannot be null");
    }
}
