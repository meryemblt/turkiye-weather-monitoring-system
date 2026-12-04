package com.example.weathercollector.monitor;

import com.example.weathercollector.dto.IconEuMetadataDto;
import com.example.weathercollector.model.ModelRunCandidate;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Component
public class ModelRunMonitor {

    private static final Duration AVAILABILITY_BUFFER = Duration.ofMinutes(10);

    public Optional<ModelRunCandidate> findReadyRun(
            IconEuMetadataDto metadata,
            Instant lastProcessedRun,
            Instant now) {

        if (metadata == null || metadata.getLastRunInitialisationTime() == null ||
                metadata.getLastRunAvailabilityTime() == null) {

            throw new IllegalArgumentException("Required ICON-EU metadata is missing.");
        }

        Instant runInitialisationTime = Instant.ofEpochSecond(
                metadata.getLastRunInitialisationTime());

        Instant availableAt = Instant.ofEpochSecond(
                metadata.getLastRunAvailabilityTime());

        if (availableAt.isBefore(runInitialisationTime)) {
            throw new IllegalStateException("Availability time cannot be before run time.");
        }

        Instant safeToFetchAt = availableAt.plus(AVAILABILITY_BUFFER);

        // The run has already been processed.
        if (lastProcessedRun != null && !runInitialisationTime.isAfter(lastProcessedRun)) {
            return Optional.empty();
        }

        // The model data is not ready yet.
        if (now.isBefore(safeToFetchAt)) {
            return Optional.empty();
        }

        return Optional.of(new ModelRunCandidate(
                runInitialisationTime,
                availableAt,
                safeToFetchAt));
    }
}