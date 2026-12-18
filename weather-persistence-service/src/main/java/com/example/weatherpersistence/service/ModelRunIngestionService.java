
package com.example.weatherpersistence.service;

import com.example.weatherpersistence.dto.ModelRunDiscoveredEvent;
import com.example.weatherpersistence.dto.ModelRunFetchFailedEvent;
import com.example.weatherpersistence.repository.ModelRunIngestionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.OptionalInt;

@Service
public class ModelRunIngestionService {

    private static final Logger log = LoggerFactory.getLogger(ModelRunIngestionService.class);

    private final ModelRunIngestionRepository repository;

    public ModelRunIngestionService(ModelRunIngestionRepository repository) {

        this.repository = repository;
    }

    @Transactional
    public boolean registerDiscoveredRun(ModelRunDiscoveredEvent event) {

        // 1. Register the newly discovered model run.
        boolean registered;
        try {
            registered = repository.registerRun(
                    event.runInitialisationTime(),
                    event.availableAt(),
                    event.safeToFetchAt());
        } catch (RuntimeException exception) {
            log.error("Failed to register discovered model run. Event ID: {}, Run: {}",
                    event.eventId(), event.runInitialisationTime(), exception);
            throw exception;
        }

        // 2. Ignore duplicate model runs.
        if (!registered) {
            return false;
        }

        // 3. Check whether the model data is available.
        if (event.safeToFetchAt().isAfter(Instant.now())) {
            try {
                repository.markWaitingForAvailability(event.runInitialisationTime());
            } catch (RuntimeException exception) {
                log.error("Failed to mark model run as WAITING_FOR_AVAILABILITY. Event ID: {}, Run: {}",
                        event.eventId(), event.runInitialisationTime(), exception);
                throw exception;
            }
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

        try {
            OptionalInt attemptCount = repository.findAttemptCountForActiveRequest(
                    event.runInitialisationTime(), event.requestId());
            if (attemptCount.isEmpty()) {
                return false;
            }

            int failedAttempts = attemptCount.getAsInt();
            if (ModelRunRetryPolicy.isFailedAttemptLimitReached(failedAttempts)) {
                boolean markedFailed = repository.failExhaustedFetchingRun(
                        event.runInitialisationTime(), event.requestId(), event.errorMessage());
                if (markedFailed) {
                    log.warn("Model run outcome=FAILED after fetch failure. Event ID: {}, Request ID: {}, Run: {}, Attempts: {}",
                            event.eventId(), event.requestId(), event.runInitialisationTime(), failedAttempts + 1);
                }
                return markedFailed;
            }

            Instant nextRetryAt = Instant.now().plus(ModelRunRetryPolicy.retryDelay(failedAttempts));
            boolean retryScheduled = repository.scheduleRetry(event.runInitialisationTime(), event.requestId(),
                    nextRetryAt, event.errorMessage());
            if (retryScheduled) {
                log.warn("Model run outcome=RETRY_WAIT. Event ID: {}, Request ID: {}, Run: {}, Attempts: {}, Next retry: {}",
                        event.eventId(), event.requestId(), event.runInitialisationTime(), failedAttempts + 1,
                        nextRetryAt);
            }
            return retryScheduled;
        } catch (RuntimeException exception) {
            log.error("Failed to update model run after fetch failure. Event ID: {}, Request ID: {}, Run: {}",
                    event.eventId(), event.requestId(), event.runInitialisationTime(), exception);
            throw exception;
        }
    }
}
