package com.example.weatherpersistence.scheduler;

import com.example.weatherpersistence.service.ModelRunFetchDispatchService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ModelRunFetchDispatchScheduler {

    private final ModelRunFetchDispatchService dispatchService;
    private final int batchSize;

    public ModelRunFetchDispatchScheduler(
            ModelRunFetchDispatchService dispatchService,
            @Value("${weather.model-run-fetch.batch-size:10}") int batchSize) {
        this.dispatchService = dispatchService;
        this.batchSize = batchSize;
    }

    @Scheduled(
            fixedDelayString = "${weather.model-run-fetch.dispatch-interval-ms:30000}",
            initialDelayString = "${weather.model-run-fetch.dispatch-initial-delay-ms:15000}")
    public void dispatchReadyRuns() {
        dispatchService.dispatchReadyRuns(batchSize);
    }
}
