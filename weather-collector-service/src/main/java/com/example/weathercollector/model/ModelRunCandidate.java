package com.example.weathercollector.model;

import java.time.Instant;

public record ModelRunCandidate(
                Instant runInitialisationTime,
                Instant availableAt,
                Instant safeToFetchAt) {
}