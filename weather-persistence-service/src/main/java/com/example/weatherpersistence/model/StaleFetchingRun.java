package com.example.weatherpersistence.model;

import java.time.Instant;
import java.util.UUID;

public record StaleFetchingRun(
        Instant runInitialisationTime,
        UUID requestId,
        int attemptCount,
        int persistedProvinceCount,
        int expectedProvinceCount) {
}
