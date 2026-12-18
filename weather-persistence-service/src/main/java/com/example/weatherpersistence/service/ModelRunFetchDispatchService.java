package com.example.weatherpersistence.service;

import com.example.weatherpersistence.dto.ModelRunFetchRequest;
import com.example.weatherpersistence.messaging.publisher.ModelRunFetchRequestPublisher;
import com.example.weatherpersistence.model.ReadyModelRun;
import com.example.weatherpersistence.model.StaleFetchingRun;
import com.example.weatherpersistence.repository.ModelRunIngestionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class ModelRunFetchDispatchService {

    private static final Logger log = LoggerFactory.getLogger(ModelRunFetchDispatchService.class);
    private static final String STALE_RECOVERY_ERROR = "Stale fetching request recovered after inactivity.";
    private static final String STALE_EXHAUSTED_ERROR =
            "Stale fetching attempt exhausted maximum failed attempts.";

    private final ModelRunIngestionRepository repository;
    private final ModelRunFetchRequestPublisher publisher;
    private final long staleFetchingTimeoutMs;

    public ModelRunFetchDispatchService(
            ModelRunIngestionRepository repository,
            ModelRunFetchRequestPublisher publisher,
            @Value("${weather.model-run-fetch.stale-fetching-timeout-ms:900000}")
            long staleFetchingTimeoutMs) {
        this.repository = repository;
        this.publisher = publisher;
        this.staleFetchingTimeoutMs = staleFetchingTimeoutMs;
    }

    public void dispatchReadyRuns(int batchSize) {
        Instant now = Instant.now();
        recoverStaleFetchingRuns(now, batchSize);

        List<ReadyModelRun> readyRuns;
        try {
            readyRuns = repository.findRunsReadyForFetching(Instant.now(), batchSize);
        } catch (RuntimeException exception) {
            log.error("Failed to query model runs ready for fetching. Batch size: {}", batchSize, exception);
            throw exception;
        }

        for (ReadyModelRun run : readyRuns) {
            Instant claimTime = Instant.now();
            UUID requestId = UUID.randomUUID();
            boolean claimed;
            try {
                claimed = repository.claimRunForFetching(run.runInitialisationTime(), claimTime, requestId);
            } catch (RuntimeException exception) {
                log.error("Failed to claim model run for fetching. Request ID: {}, Run: {}",
                        requestId, run.runInitialisationTime(), exception);
                throw exception;
            }
            if (!claimed) {
                log.debug("Model run claim lost; skipping dispatch. Request ID: {}, Run: {}",
                        requestId, run.runInitialisationTime());
                continue;
            }

            ModelRunFetchRequest request = new ModelRunFetchRequest(
                    requestId, run.runInitialisationTime(), Instant.now());
            try {
                publisher.publish(request);
            } catch (RuntimeException publishError) {
                schedulePublishRetry(run, requestId, publishError);
            }
        }
    }

    private void recoverStaleFetchingRuns(Instant now, int batchSize) {
        Instant staleBefore = now.minusMillis(staleFetchingTimeoutMs);
        List<StaleFetchingRun> staleRuns;
        try {
            staleRuns = repository.findStaleFetchingRuns(staleBefore, batchSize);
        } catch (RuntimeException exception) {
            log.error("Failed to query stale FETCHING model runs. Batch size: {}, Stale before: {}",
                    batchSize, staleBefore, exception);
            throw exception;
        }

        for (StaleFetchingRun run : staleRuns) {
            try {
                recoverStaleFetchingRun(run, now, staleBefore);
            } catch (RuntimeException exception) {
                log.error("Failed to recover stale model run. Request ID: {}, Run: {}",
                        run.requestId(), run.runInitialisationTime(), exception);
                throw exception;
            }
        }
    }

    private void recoverStaleFetchingRun(StaleFetchingRun run, Instant now, Instant staleBefore) {
            if (run.requestId() == null) {
                log.warn("Skipping stale FETCHING model run with null active_request_id. Run: {}",
                        run.runInitialisationTime());
                return;
            }

            if (run.persistedProvinceCount() == run.expectedProvinceCount()) {
                boolean finalized = repository.finalizeStaleFetchingRun(
                        run.runInitialisationTime(), run.requestId(), staleBefore);
                if (finalized) {
                    log.info("Model run recovery outcome=PERSISTED. Request ID: {}, Run: {}",
                            run.requestId(), run.runInitialisationTime());
                } else {
                    log.debug("Stale finalization CAS lost; skipping. Request ID: {}, Run: {}",
                            run.requestId(), run.runInitialisationTime());
                }
                return;
            }

            if (ModelRunRetryPolicy.isFailedAttemptLimitReached(run.attemptCount())) {
                boolean failed = repository.failStaleFetchingRun(
                        run.runInitialisationTime(), run.requestId(), STALE_EXHAUSTED_ERROR, staleBefore);
                if (failed) {
                    log.warn("Model run recovery outcome=FAILED after maximum attempts. Request ID: {}, Run: {}, Attempts: {}",
                            run.requestId(), run.runInitialisationTime(), run.attemptCount() + 1);
                } else {
                    log.debug("Stale failure CAS lost; skipping. Request ID: {}, Run: {}",
                            run.requestId(), run.runInitialisationTime());
                }
                return;
            }

            Instant nextRetryAt = now.plus(ModelRunRetryPolicy.retryDelay(run.attemptCount()));
            boolean recovered = repository.recoverStaleFetchingRun(
                    run.runInitialisationTime(), run.requestId(), nextRetryAt,
                    STALE_RECOVERY_ERROR, staleBefore);
            if (recovered) {
                log.warn("Model run recovery outcome=RETRY_WAIT. Request ID: {}, Run: {}, Attempts: {}, Next retry: {}",
                        run.requestId(), run.runInitialisationTime(), run.attemptCount() + 1, nextRetryAt);
            } else {
                log.debug("Stale recovery CAS lost; skipping. Request ID: {}, Run: {}",
                        run.requestId(), run.runInitialisationTime());
            }
    }

    private void schedulePublishRetry(ReadyModelRun run, UUID requestId, RuntimeException publishError) {
        String errorMessage = publishError.getMessage() == null || publishError.getMessage().isBlank()
                ? publishError.getClass().getSimpleName()
                : publishError.getMessage();

        try {
            if (ModelRunRetryPolicy.isFailedAttemptLimitReached(run.attemptCount())) {
                boolean failed = repository.failExhaustedFetchingRun(
                        run.runInitialisationTime(), requestId, errorMessage);
                if (failed) {
                    log.warn("Model run outcome=FAILED after maximum publish attempts. Request ID: {}, Run: {}, Error: {}",
                            requestId, run.runInitialisationTime(), errorMessage);
                } else {
                    log.error("Could not persist model run outcome=FAILED. Request ID: {}, Run: {}, Error: {}",
                            requestId, run.runInitialisationTime(), errorMessage);
                }
                return;
            }

            Instant nextRetryAt = Instant.now().plus(ModelRunRetryPolicy.retryDelay(run.attemptCount()));
            boolean scheduled = repository.scheduleRetry(
                    run.runInitialisationTime(), requestId, nextRetryAt, errorMessage);
            if (scheduled) {
                log.warn("Model run outcome=RETRY_WAIT after publish failure. Request ID: {}, Run: {}, Next retry: {}, Error: {}",
                        requestId, run.runInitialisationTime(), nextRetryAt, errorMessage);
            } else {
                log.error("Could not persist model run outcome=RETRY_WAIT. Request ID: {}, Run: {}, Error: {}",
                        requestId, run.runInitialisationTime(), errorMessage);
            }
        } catch (RuntimeException retryError) {
            log.error("Failed to persist model run retry outcome. Request ID: {}, Run: {}",
                    requestId, run.runInitialisationTime(), retryError);
        }
    }

}
