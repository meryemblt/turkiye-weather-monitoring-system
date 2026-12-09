
package com.example.weatherpersistence.model;

import java.time.Instant;

public record ReadyModelRun(
        String modelName,
        Instant runInitialisationTime,
        Instant availableAt,
        Instant safeToFetchAt,
        ModelRunStatus status,
        int attemptCount) {
}
