package com.example.weathercollector.messaging.consumer;

import com.example.weathercollector.client.OpenMeteoClient;
import com.example.weathercollector.dto.OpenMeteoResponse;
import com.example.weathercollector.messaging.dto.ForecastWeatherEvent;
import com.example.weathercollector.messaging.dto.ModelRunFetchFailedEvent;
import com.example.weathercollector.messaging.dto.ModelRunFetchRequest;
import com.example.weathercollector.messaging.mapper.WeatherEventMapper;
import com.example.weathercollector.messaging.publisher.ForecastWeatherEventPublisher;
import com.example.weathercollector.messaging.publisher.ModelRunFetchFailedEventPublisher;
import com.example.weathercollector.province.Province;
import com.example.weathercollector.province.ProvinceLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

@Component
public class ModelRunFetchRequestConsumer {

    private static final Logger log = LoggerFactory.getLogger(ModelRunFetchRequestConsumer.class);
    private static final String QUEUE = "model.run.fetch.queue";
    private static final int EXPECTED_PROVINCE_COUNT = 81;

    private final ProvinceLoader provinceLoader;
    private final OpenMeteoClient openMeteoClient;
    private final WeatherEventMapper weatherEventMapper;
    private final ForecastWeatherEventPublisher forecastWeatherEventPublisher;
    private final ModelRunFetchFailedEventPublisher modelRunFetchFailedEventPublisher;
    private final MeterRegistry meterRegistry;
    private final Counter fetchSuccessCounter;
    private final Counter fetchFailureCounter;
    private final Counter fetchedRecordsCounter;
    private final Counter publishedEventsCounter;
    private final Timer fetchDuration;

    public ModelRunFetchRequestConsumer(
            ProvinceLoader provinceLoader,
            OpenMeteoClient openMeteoClient,
            WeatherEventMapper weatherEventMapper,
            ForecastWeatherEventPublisher forecastWeatherEventPublisher,
            ModelRunFetchFailedEventPublisher modelRunFetchFailedEventPublisher,
            MeterRegistry meterRegistry) {

        this.provinceLoader = provinceLoader;
        this.openMeteoClient = openMeteoClient;
        this.weatherEventMapper = weatherEventMapper;
        this.forecastWeatherEventPublisher = forecastWeatherEventPublisher;
        this.modelRunFetchFailedEventPublisher = modelRunFetchFailedEventPublisher;
        this.meterRegistry = meterRegistry;

        this.fetchSuccessCounter = Counter.builder("weather.forecast.fetch.success")
                .description("Successful forecast fetch requests")
                .register(meterRegistry);

        this.fetchFailureCounter = Counter.builder("weather.forecast.fetch.failure")
                .description("Failed forecast fetch requests")
                .register(meterRegistry);

        this.fetchedRecordsCounter = Counter.builder("weather.forecast.records.fetched")
                .description("Successfully fetched forecast province records")
                .register(meterRegistry);

        this.publishedEventsCounter = Counter.builder("weather.forecast.events.published")
                .description("Successfully published forecast events")
                .register(meterRegistry);

        this.fetchDuration = Timer.builder("weather.forecast.fetch.duration")
                .description("Forecast fetch processing duration")
                .register(meterRegistry);
    }

    @RabbitListener(queues = QUEUE)
    public void consume(ModelRunFetchRequest request) {
        validateRequest(request);

        Timer.Sample sample = Timer.start(meterRegistry);

        try {
            try {
                List<Province> provinces = provinceLoader.loadProvinces();
                if (provinces == null || provinces.size() != EXPECTED_PROVINCE_COUNT) {
                    throw new IllegalStateException("Expected exactly 81 provinces for model run forecast fetch.");
                }

                List<OpenMeteoResponse> responses = openMeteoClient.fetchForecastForRun(
                        provinces, request.runInitialisationTime());
                validateResponses(responses, provinces.size());

                fetchedRecordsCounter.increment(responses.size());

                List<ForecastWeatherEvent> events = new ArrayList<>(EXPECTED_PROVINCE_COUNT);
                for (int i = 0; i < provinces.size(); i++) {
                    ForecastWeatherEvent event = weatherEventMapper.toForecastEvent(
                            provinces.get(i), responses.get(i),
                            request.runInitialisationTime(), request.requestId());
                    validateMappedEvent(event, request);
                    events.add(event);
                }

                for (ForecastWeatherEvent event : events) {
                    forecastWeatherEventPublisher.publish(event);
                    publishedEventsCounter.increment();
                }

                fetchSuccessCounter.increment();

                log.info("Published {} forecast weather events for model run {} and request {}.",
                        events.size(), request.runInitialisationTime(), request.requestId());

            } catch (RuntimeException exception) {
                fetchFailureCounter.increment();

                log.error("Model run forecast fetch failed. Request ID: {}, Run: {}.",
                        request.requestId(), request.runInitialisationTime(), exception);

                ModelRunFetchFailedEvent failureEvent = createFailureEvent(request, exception);
                try {
                    modelRunFetchFailedEventPublisher.publish(failureEvent);
                } catch (RuntimeException publishException) {
                    log.error("Failed to publish model run fetch failure event. Event ID: {}, Request ID: {}, Run: {}",
                            failureEvent.eventId(), failureEvent.requestId(), failureEvent.runInitialisationTime(),
                            publishException);
                    throw publishException;
                }
            }
        } finally {
            sample.stop(fetchDuration);
        }
    }

    private void validateRequest(ModelRunFetchRequest request) {
        if (request == null || request.requestId() == null || request.runInitialisationTime() == null
                || request.requestedAt() == null) {
            throw new IllegalArgumentException("Model run fetch request and its required fields cannot be null.");
        }
    }

    private void validateResponses(List<OpenMeteoResponse> responses, int expectedCount) {
        if (responses == null || responses.size() != expectedCount) {
            throw new IllegalStateException("Open-Meteo response count does not match the province count. Expected: "
                    + expectedCount + ", received: " + (responses == null ? 0 : responses.size()));
        }
        for (int i = 0; i < responses.size(); i++) {
            if (responses.get(i) == null) {
                throw new IllegalStateException("Open-Meteo response is null at province index " + i + ".");
            }
        }
    }

    private void validateMappedEvent(ForecastWeatherEvent event, ModelRunFetchRequest request) {
        if (event == null || !request.requestId().equals(event.requestId())
                || !request.runInitialisationTime().equals(event.runInitialisationTime())) {
            throw new IllegalStateException("Forecast mapper returned an event with invalid request metadata.");
        }
    }

    private ModelRunFetchFailedEvent createFailureEvent(ModelRunFetchRequest request, RuntimeException exception) {
        String errorMessage = exception.getMessage();
        if (errorMessage == null || errorMessage.isBlank()) {
            errorMessage = exception.getClass().getSimpleName();
        }
        return new ModelRunFetchFailedEvent(
                UUID.randomUUID(),
                request.requestId(),
                request.runInitialisationTime(),
                Instant.now(),
                errorMessage);
    }
}
