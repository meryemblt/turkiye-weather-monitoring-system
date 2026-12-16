
package com.example.weatherpersistence.service;

import com.example.weatherpersistence.dto.ModelRunDiscoveredEvent;
import com.example.weatherpersistence.dto.ModelRunFetchFailedEvent;
import com.example.weatherpersistence.repository.ModelRunIngestionRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.OptionalInt;

@Service
public class ModelRunIngestionService {

    private final ModelRunIngestionRepository repository;

    public ModelRunIngestionService(ModelRunIngestionRepository repository) {

        this.repository = repository;
    }

    @Transactional
    public boolean registerDiscoveredRun(ModelRunDiscoveredEvent event) {

        // 1. Register the newly discovered model run.
        boolean registered = repository.registerRun(
                event.runInitialisationTime(),
                event.availableAt(),
                event.safeToFetchAt());

        // 2. Ignore duplicate model runs.
        if (!registered) {
            return false;
        }

        // 3. Check whether the model data is available.
        if (event.safeToFetchAt().isAfter(Instant.now())) {
            repository.markWaitingForAvailability(
                    event.runInitialisationTime());
        }
        return true;
    }

    @Transactional
    public boolean handleFetchFailed(ModelRunFetchFailedEvent event) {
        if (event == null || event.eventId() == null || event.requestId() == null
                || event.runInitialisationTime() == null || event.occurredAt() == null
                || event.errorMessage() == null || event.errorMessage().isBlank()) {
            throw new IllegalArgumentException("Invalid model run fetch failure event.");
        }

        OptionalInt attemptCount = repository.findAttemptCountForActiveRequest(
                event.runInitialisationTime(), event.requestId());
        if (attemptCount.isEmpty()) {
            return false;
        }

        int failedAttempts = attemptCount.getAsInt();
        if (ModelRunRetryPolicy.isFailedAttemptLimitReached(failedAttempts)) {
            return repository.failExhaustedFetchingRun(
                    event.runInitialisationTime(), event.requestId(), event.errorMessage());
        }

        Instant nextRetryAt = Instant.now().plus(ModelRunRetryPolicy.retryDelay(failedAttempts));
        return repository.scheduleRetry(event.runInitialisationTime(), event.requestId(), nextRetryAt,
                event.errorMessage());
    }
}
