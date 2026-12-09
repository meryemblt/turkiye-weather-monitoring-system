
/*Bu sınıfın görevleri:
- Belirli aralıklarla metadata kontrolü yapmak.
- Yeni model run tespit etmek.
- ModelRunDiscoveredEvent oluşturmak.
- RabbitMQ üzerinden mesajı göndermek.
- Başarılı gönderimden sonra son keşfedilen run zamanını güncellemek.*/

package com.example.weathercollector.monitor;

import com.example.weathercollector.messaging.dto.ModelRunDiscoveredEvent;
import com.example.weathercollector.messaging.publisher.ModelRunEventPublisher;
import com.example.weathercollector.model.ModelRunCandidate;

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

    private static final String MODEL_NAME = "dwd_icon_eu";

    private final IconEuModelRunDetectionService detectionService;
    private final ModelRunEventPublisher eventPublisher;

    private final AtomicReference<Instant> lastDiscoveredRun = new AtomicReference<>();

    public IconEuModelRunScheduler(
            IconEuModelRunDetectionService detectionService,
            ModelRunEventPublisher eventPublisher) {

        this.detectionService = detectionService;
        this.eventPublisher = eventPublisher;
    }

    // check every 5 minutes initialDelay:10 seconds
    @Scheduled(fixedDelayString = "${weather.icon-eu.metadata-check-interval-ms:300000}", initialDelayString = "${weather.icon-eu.metadata-initial-delay-ms:10000}")
    public void checkForNewModelRun() {
        try {
            // 1. Check for a new ICON-EU model run
            Optional<ModelRunCandidate> candidate = detectionService.checkForNewRun(
                    lastDiscoveredRun.get());

            if (candidate.isEmpty()) {
                log.debug("No new ICON-EU model run discovered.");
                return;
            }

            ModelRunCandidate run = candidate.get();

            // 2. Create model run event
            ModelRunDiscoveredEvent event = new ModelRunDiscoveredEvent(
                    UUID.randomUUID(),
                    MODEL_NAME,
                    run.runInitialisationTime(),
                    run.availableAt(),
                    run.safeToFetchAt());

            // 3. Publish event to RabbitMQ
            eventPublisher.publish(event);

            // 4. Update last discovered run after successful publishing
            lastDiscoveredRun.set(run.runInitialisationTime());

            log.info("New ICON-EU model run discovered and published. Run: {}", run.runInitialisationTime());

        } catch (Exception ex) {

            log.error("Failed to check or publish ICON-EU model run.", ex);
        }
    }
}
