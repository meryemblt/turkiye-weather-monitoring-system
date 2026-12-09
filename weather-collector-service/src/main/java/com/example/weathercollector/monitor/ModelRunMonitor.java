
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

    public Optional<ModelRunCandidate> findNewRun(IconEuMetadataDto metadata, Instant lastDiscoveredRun) {

        ModelRunCandidate candidate = createCandidate(metadata);

        // Ignore already discovered model runs.
        if (lastDiscoveredRun != null &&
                !candidate.runInitialisationTime()
                        .isAfter(lastDiscoveredRun)) {

            return Optional.empty();
        }

        return Optional.of(candidate);
    }

    public Optional<ModelRunCandidate> findReadyRun(
            IconEuMetadataDto metadata,
            Instant lastProcessedRun,
            Instant now) {

        Optional<ModelRunCandidate> candidate = findNewRun(metadata, lastProcessedRun);

        if (candidate.isEmpty()) {
            return Optional.empty();
        }

        // The model data is not ready yet.
        if (now.isBefore(candidate.get().safeToFetchAt())) {
            return Optional.empty();
        }

        return candidate;
    }

    private ModelRunCandidate createCandidate(IconEuMetadataDto metadata) {

        if (metadata == null ||
                metadata.getLastRunInitialisationTime() == null ||
                metadata.getLastRunAvailabilityTime() == null) {

            throw new IllegalArgumentException(
                    "Required ICON-EU metadata is missing.");
        }

        Instant runInitialisationTime = Instant.ofEpochSecond(
                metadata.getLastRunInitialisationTime());

        Instant availableAt = Instant.ofEpochSecond(
                metadata.getLastRunAvailabilityTime());

        if (availableAt.isBefore(runInitialisationTime)) {
            throw new IllegalStateException(
                    "Availability time cannot be before run time.");
        }

        Instant safeToFetchAt = availableAt.plus(AVAILABILITY_BUFFER);

        return new ModelRunCandidate(
                runInitialisationTime,
                availableAt,
                safeToFetchAt);
    }
}
