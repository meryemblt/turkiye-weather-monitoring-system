package com.example.weatherpersistence.service;

import com.example.weatherpersistence.dto.ModelRunFetchRequest;
import com.example.weatherpersistence.messaging.publisher.ModelRunFetchRequestPublisher;
import com.example.weatherpersistence.model.ReadyModelRun;
import com.example.weatherpersistence.repository.ModelRunIngestionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class ModelRunFetchDispatchService {

    private static final Logger log = LoggerFactory.getLogger(ModelRunFetchDispatchService.class);
    private final ModelRunIngestionRepository repository;
    private final ModelRunFetchRequestPublisher publisher;

    public ModelRunFetchDispatchService(
            ModelRunIngestionRepository repository,
            ModelRunFetchRequestPublisher publisher) {
        this.repository = repository;
        this.publisher = publisher;
    }

    public void dispatchReadyRuns(int batchSize) {
        Instant now = Instant.now();
        List<ReadyModelRun> readyRuns = repository.findRunsReadyForFetching(now, batchSize);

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

    private void schedulePublishRetry(ReadyModelRun run, UUID requestId, RuntimeException publishError) {
        Instant nextRetryAt = Instant.now().plus(ModelRunRetryPolicy.retryDelay(run.attemptCount()));
        String errorMessage = publishError.getMessage() == null || publishError.getMessage().isBlank()
                ? publishError.getClass().getSimpleName()
                : publishError.getMessage();

        try {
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
