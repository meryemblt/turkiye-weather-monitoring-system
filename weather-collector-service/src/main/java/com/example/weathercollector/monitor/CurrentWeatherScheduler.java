
package com.example.weathercollector.monitor;

import com.example.weathercollector.client.OpenMeteoClient;
import com.example.weathercollector.dto.OpenMeteoResponse;
import com.example.weathercollector.messaging.dto.CurrentWeatherEvent;
import com.example.weathercollector.messaging.mapper.WeatherEventMapper;
import com.example.weathercollector.messaging.publisher.CurrentWeatherEventPublisher;
import com.example.weathercollector.province.Province;
import com.example.weathercollector.province.ProvinceLoader;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
public class CurrentWeatherScheduler {

    private static final Logger log = LoggerFactory.getLogger(CurrentWeatherScheduler.class);

    private final ProvinceLoader provinceLoader;
    private final OpenMeteoClient openMeteoClient;
    private final WeatherEventMapper weatherEventMapper;
    private final CurrentWeatherEventPublisher eventPublisher;

    private final Counter collectionSuccessCounter;
    private final Counter collectionFailureCounter;
    private final Counter publishedEventsCounter;
    private final Timer collectionDuration;

    public CurrentWeatherScheduler(
            ProvinceLoader provinceLoader,
            OpenMeteoClient openMeteoClient,
            WeatherEventMapper weatherEventMapper,
            CurrentWeatherEventPublisher eventPublisher,
            MeterRegistry meterRegistry) {

        this.provinceLoader = provinceLoader;
        this.openMeteoClient = openMeteoClient;
        this.weatherEventMapper = weatherEventMapper;
        this.eventPublisher = eventPublisher;

        this.collectionSuccessCounter = Counter.builder("weather.current.collection.success")
                .description("Successful current weather collections")
                .register(meterRegistry);

        this.collectionFailureCounter = Counter.builder("weather.current.collection.failure")
                .description("Failed current weather collections")
                .register(meterRegistry);

        this.publishedEventsCounter = Counter.builder("weather.current.events.published")
                .description("Successfully published current weather events")
                .register(meterRegistry);

        this.collectionDuration = Timer.builder("weather.current.collection.duration")
                .description("Current weather collection duration")
                .register(meterRegistry);
    }

    @Scheduled(fixedDelayString = "${weather.current.collection-interval-ms:900000}", initialDelayString = "${weather.current.collection-initial-delay-ms:10000}")
    public void collectCurrentWeather() {
        Timer.Sample sample = Timer.start();
        int publishedCount = 0;
        Province currentProvince = null;
        UUID currentEventId = null;

        try {
            List<Province> provinces = provinceLoader.loadProvinces();
            List<OpenMeteoResponse> responses = openMeteoClient.fetchCurrentWeather(provinces);

            for (int i = 0; i < provinces.size(); i++) {
                currentProvince = provinces.get(i);
                currentEventId = null;

                CurrentWeatherEvent event = weatherEventMapper.toCurrentEvent(currentProvince, responses.get(i));

                currentEventId = event.eventId();
                eventPublisher.publish(event);

                publishedEventsCounter.increment();
                publishedCount++;
            }

            collectionSuccessCounter.increment();
            log.info("Current weather collection completed. Published events: {}", publishedCount);

        } catch (RuntimeException ex) {
            collectionFailureCounter.increment();

            log.error("Current weather collection failed after publishing {} events. Event ID: {}, Province: {}",
                    publishedCount, currentEventId,
                    currentProvince == null ? null : currentProvince.getName(), ex);
            throw ex;

        } finally {
            sample.stop(collectionDuration);
        }
    }
}
