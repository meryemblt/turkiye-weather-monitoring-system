
package com.example.weathercollector.monitor;

import com.example.weathercollector.messaging.dto.ModelRunDiscoveredEvent;
import com.example.weathercollector.messaging.publisher.ModelRunEventPublisher;
import com.example.weathercollector.model.ModelRunCandidate;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

@Component
public class IconEuModelRunScheduler {

    private static final Logger log = LoggerFactory.getLogger(IconEuModelRunScheduler.class);

    private final IconEuModelRunDetectionService detectionService;
    private final ModelRunEventPublisher eventPublisher;

    private final AtomicReference<Instant> lastDiscoveredRun = new AtomicReference<>();

    private final Counter metadataSuccessCounter;
    private final Counter metadataFailureCounter;
    private final Counter discoveredCounter;
    private final Counter publishFailureCounter;
    private final Timer metadataCheckDuration;
    private final MeterRegistry meterRegistry;

    public IconEuModelRunScheduler(
            IconEuModelRunDetectionService detectionService,
            ModelRunEventPublisher eventPublisher,
            MeterRegistry meterRegistry) {

        this.detectionService = detectionService;
        this.eventPublisher = eventPublisher;
        this.meterRegistry = meterRegistry;
        this.metadataSuccessCounter = Counter.builder("weather.model_run.metadata.success")
                .description("Successful ICON-EU metadata checks")
                .register(meterRegistry);

        this.metadataFailureCounter = Counter.builder("weather.model_run.metadata.failure")
                .description("Failed ICON-EU metadata checks")
                .register(meterRegistry);

        this.discoveredCounter = Counter.builder("weather.model_run.discovered")
                .description("Detected ICON-EU model runs")
                .register(meterRegistry);

        this.publishFailureCounter = Counter.builder("weather.model_run.publish.failure")
                .description("Failed model run event publications")
                .register(meterRegistry);

        this.metadataCheckDuration = Timer.builder("weather.model_run.metadata.duration")
                .description("ICON-EU metadata check duration")
                .register(meterRegistry);
    }

    @Scheduled(fixedDelayString = "${weather.icon-eu.metadata-check-interval-ms:300000}", initialDelayString = "${weather.icon-eu.metadata-initial-delay-ms:10000}")
    public void checkForNewModelRun() {
        Optional<ModelRunCandidate> candidate;
        Timer.Sample sample = Timer.start(meterRegistry);

        try {
            candidate = detectionService.checkForNewRun(lastDiscoveredRun.get());
            metadataSuccessCounter.increment();
        } catch (Exception ex) {
            metadataFailureCounter.increment();
            log.error("Failed to check ICON-EU metadata.", ex);
            return;
        } finally {
            sample.stop(metadataCheckDuration);
        }

        if (candidate.isEmpty()) {
            log.debug("No new ICON-EU model run discovered.");
            return;
        }

        ModelRunCandidate run = candidate.get();
        UUID eventId = UUID.randomUUID();

        discoveredCounter.increment();

        try {
            ModelRunDiscoveredEvent event = new ModelRunDiscoveredEvent(
                    eventId,
                    run.runInitialisationTime(),
                    run.availableAt(),
                    run.safeToFetchAt());

            eventPublisher.publish(event);
            lastDiscoveredRun.set(run.runInitialisationTime());

        } catch (Exception ex) {
            publishFailureCounter.increment();
            log.error("Failed to publish ICON-EU model run event. Event ID: {}, Run: {}",
                    eventId, run.runInitialisationTime(), ex);
        }
    }

}
