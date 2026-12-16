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

        List<ReadyModelRun> readyRuns = repository.findRunsReadyForFetching(Instant.now(), batchSize);

        for (ReadyModelRun run : readyRuns) {
            Instant claimTime = Instant.now();
            UUID requestId = UUID.randomUUID();
            boolean claimed = repository.claimRunForFetching(
                    run.runInitialisationTime(), claimTime, requestId);
            if (!claimed) {
                log.debug("Model run claim lost; skipping dispatch. Run: {}", run.runInitialisationTime());
                continue;
            }

            ModelRunFetchRequest request = new ModelRunFetchRequest(
                    requestId, run.runInitialisationTime(), Instant.now());
            try {
                publisher.publish(request);
                log.info("Model run fetch request confirmed. Request ID: {}, Run: {}",
                        request.requestId(), request.runInitialisationTime());
            } catch (RuntimeException publishError) {
                schedulePublishRetry(run, requestId, publishError);
            }
        }
    }

    private void recoverStaleFetchingRuns(Instant now, int batchSize) {
        Instant staleBefore = now.minusMillis(staleFetchingTimeoutMs);
        List<StaleFetchingRun> staleRuns = repository.findStaleFetchingRuns(staleBefore, batchSize);

        for (StaleFetchingRun run : staleRuns) {
            if (run.requestId() == null) {
                log.warn("Skipping stale FETCHING model run with null active_request_id. Run: {}",
                        run.runInitialisationTime());
                continue;
            }

            if (run.persistedProvinceCount() == run.expectedProvinceCount()) {
                boolean finalized = repository.finalizeStaleFetchingRun(
                        run.runInitialisationTime(), run.requestId(), staleBefore);
                if (finalized) {
                    log.info("Stale FETCHING model run finalized as PERSISTED. Run: {}",
                            run.runInitialisationTime());
                } else {
                    log.debug("Stale finalization CAS lost; skipping. Run: {}",
                            run.runInitialisationTime());
                }
                continue;
            }

            if (ModelRunRetryPolicy.isFailedAttemptLimitReached(run.attemptCount())) {
                boolean failed = repository.failStaleFetchingRun(
                        run.runInitialisationTime(), run.requestId(), STALE_EXHAUSTED_ERROR, staleBefore);
                if (failed) {
                    log.warn("Stale FETCHING model run marked FAILED after reaching maximum failed attempts. Run: {}",
                            run.runInitialisationTime());
                } else {
                    log.debug("Stale failure CAS lost; skipping. Run: {}", run.runInitialisationTime());
                }
                continue;
            }

            Instant nextRetryAt = now.plus(ModelRunRetryPolicy.retryDelay(run.attemptCount()));
            boolean recovered = repository.recoverStaleFetchingRun(
                    run.runInitialisationTime(), run.requestId(), nextRetryAt,
                    STALE_RECOVERY_ERROR, staleBefore);
            if (recovered) {
                log.warn("Stale FETCHING model run retry scheduled at {}. Run: {}, Attempts: {}",
                        nextRetryAt, run.runInitialisationTime(), run.attemptCount() + 1);
            } else {
                log.debug("Stale recovery CAS lost; skipping. Run: {}", run.runInitialisationTime());
            }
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
                    log.warn("Model run fetch request failed; maximum failed attempts reached; marked FAILED. Run: {}, Error: {}",
                            run.runInitialisationTime(), errorMessage);
                } else {
                    log.error("Could not mark model run FAILED after exhausted attempts. Run: {}, Error: {}",
                            run.runInitialisationTime(), errorMessage);
                }
                return;
            }

            Instant nextRetryAt = Instant.now().plus(ModelRunRetryPolicy.retryDelay(run.attemptCount()));
            boolean scheduled = repository.scheduleRetry(
                    run.runInitialisationTime(), requestId, nextRetryAt, errorMessage);
            if (scheduled) {
                log.warn("Model run fetch request failed; retry scheduled at {}. Run: {}, Error: {}",
                        nextRetryAt, run.runInitialisationTime(), errorMessage);
            } else {
                log.error("Could not schedule model run fetch retry. Run: {}, Error: {}",
                        run.runInitialisationTime(), errorMessage);
            }
        } catch (RuntimeException retryError) {
            log.error("Failed to persist model run fetch retry. Run: {}",
                    run.runInitialisationTime(), retryError);
        }
    }

}
