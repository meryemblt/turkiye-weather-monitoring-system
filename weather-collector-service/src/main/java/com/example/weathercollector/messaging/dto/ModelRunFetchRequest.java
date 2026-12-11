package com.example.weathercollector.messaging.dto;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record ModelRunFetchRequest(
        UUID requestId,
        Instant runInitialisationTime,
        Instant requestedAt) {

    public ModelRunFetchRequest {
        Objects.requireNonNull(requestId, "requestId cannot be null");
        Objects.requireNonNull(runInitialisationTime, "runInitialisationTime cannot be null");
        Objects.requireNonNull(requestedAt, "requestedAt cannot be null");
    }
}
