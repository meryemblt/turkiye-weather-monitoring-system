
package com.example.weatherpersistence.model;

import java.time.Instant;

public record ReadyModelRun(
        Instant runInitialisationTime,
        Instant availableAt,
        Instant safeToFetchAt,
        ModelRunStatus status,
        int attemptCount) {
}
