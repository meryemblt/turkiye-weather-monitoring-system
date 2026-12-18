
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
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith({ MockitoExtension.class, OutputCaptureExtension.class })
class ModelRunFetchRequestConsumerTest {

    private static final Instant RUN_TIME = Instant.parse("2026-12-11T06:00:00Z");
    private static final UUID REQUEST_ID = UUID.fromString("d9f62aa0-220c-4cd7-a117-2111d1693001");

    @Mock
    private ProvinceLoader provinceLoader;
    @Mock
    private OpenMeteoClient openMeteoClient;
    @Mock
    private WeatherEventMapper weatherEventMapper;
    @Mock
    private ForecastWeatherEventPublisher forecastWeatherEventPublisher;
    @Mock
    private ModelRunFetchFailedEventPublisher modelRunFetchFailedEventPublisher;

    private ModelRunFetchRequestConsumer consumer;
    private SimpleMeterRegistry meterRegistry;
    private List<Province> provinces;
    private List<OpenMeteoResponse> responses;
    private ModelRunFetchRequest request;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();

        consumer = new ModelRunFetchRequestConsumer(
                provinceLoader,
                openMeteoClient,
                weatherEventMapper,
                forecastWeatherEventPublisher,
                modelRunFetchFailedEventPublisher,
                meterRegistry);

        provinces = createProvinces();
        responses = createResponses();
        request = new ModelRunFetchRequest(
                REQUEST_ID, RUN_TIME, Instant.parse("2026-12-11T06:10:00Z"));
    }

    @AfterEach
    void tearDown() {
        meterRegistry.close();
    }

    @Test
    void processesRequestForAllProvincesAndPublishes81ForecastEventsWithSharedMetadata() {
        when(provinceLoader.loadProvinces()).thenReturn(provinces);
        when(openMeteoClient.fetchForecastForRun(provinces, RUN_TIME)).thenReturn(responses);

        List<ForecastWeatherEvent> mappedEvents = new ArrayList<>();

        when(weatherEventMapper.toForecastEvent(any(Province.class), any(OpenMeteoResponse.class),
                eq(RUN_TIME), eq(REQUEST_ID))).thenAnswer(invocation -> {
                    ForecastWeatherEvent event = createForecastEvent(
                            invocation.getArgument(2), invocation.getArgument(3));
                    mappedEvents.add(event);
                    return event;
                });

        consumer.consume(request);

        verify(provinceLoader).loadProvinces();
        verify(openMeteoClient).fetchForecastForRun(provinces, RUN_TIME);

        ArgumentCaptor<Province> provinceCaptor = ArgumentCaptor.forClass(Province.class);
        ArgumentCaptor<OpenMeteoResponse> responseCaptor = ArgumentCaptor.forClass(OpenMeteoResponse.class);
        ArgumentCaptor<Instant> runCaptor = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<UUID> requestIdCaptor = ArgumentCaptor.forClass(UUID.class);

        verify(weatherEventMapper, times(81)).toForecastEvent(
                provinceCaptor.capture(), responseCaptor.capture(),
                runCaptor.capture(), requestIdCaptor.capture());

        assertThat(provinceCaptor.getAllValues()).containsExactlyElementsOf(provinces);
        assertThat(responseCaptor.getAllValues()).containsExactlyElementsOf(responses);
        assertThat(runCaptor.getAllValues()).containsOnly(RUN_TIME);
        assertThat(requestIdCaptor.getAllValues()).containsOnly(REQUEST_ID);

        ArgumentCaptor<ForecastWeatherEvent> eventCaptor = ArgumentCaptor.forClass(ForecastWeatherEvent.class);

        verify(forecastWeatherEventPublisher, times(81)).publish(eventCaptor.capture());

        assertThat(eventCaptor.getAllValues()).containsExactlyElementsOf(mappedEvents);
        assertThat(eventCaptor.getAllValues()).hasSize(81).allSatisfy(event -> {
            assertThat(event.requestId()).isEqualTo(REQUEST_ID);
            assertThat(event.runInitialisationTime()).isEqualTo(RUN_TIME);
        });

        verify(modelRunFetchFailedEventPublisher, never()).publish(any());

        assertThat(counter("weather.forecast.fetch.success")).isEqualTo(1);
        assertThat(counter("weather.forecast.fetch.failure")).isZero();
        assertThat(counter("weather.forecast.records.fetched")).isEqualTo(81);
        assertThat(counter("weather.forecast.events.published")).isEqualTo(81);
        assertThat(timerCount()).isEqualTo(1);
    }

    @Test
    void publishesFailureEventWhenOpenMeteoRequestFails() {
        when(provinceLoader.loadProvinces()).thenReturn(provinces);
        when(openMeteoClient.fetchForecastForRun(provinces, RUN_TIME))
                .thenThrow(new IllegalStateException("Open-Meteo unavailable"));

        Instant before = Instant.now();
        consumer.consume(request);
        Instant after = Instant.now();

        ArgumentCaptor<ModelRunFetchFailedEvent> failureCaptor = ArgumentCaptor
                .forClass(ModelRunFetchFailedEvent.class);

        verify(modelRunFetchFailedEventPublisher).publish(failureCaptor.capture());

        ModelRunFetchFailedEvent failure = failureCaptor.getValue();

        assertThat(failure.eventId()).isNotNull().isNotEqualTo(REQUEST_ID);
        assertThat(failure.requestId()).isEqualTo(REQUEST_ID);
        assertThat(failure.runInitialisationTime()).isEqualTo(RUN_TIME);
        assertThat(failure.occurredAt()).isBetween(before, after);
        assertThat(failure.errorMessage()).contains("Open-Meteo unavailable");

        verifyNoInteractions(weatherEventMapper, forecastWeatherEventPublisher);

        assertThat(counter("weather.forecast.fetch.success")).isZero();
        assertThat(counter("weather.forecast.fetch.failure")).isEqualTo(1);
        assertThat(counter("weather.forecast.records.fetched")).isZero();
        assertThat(counter("weather.forecast.events.published")).isZero();
        assertThat(timerCount()).isEqualTo(1);
    }

    @Test
    void publishesFailureEventWhenForecastMappingFails() {
        when(provinceLoader.loadProvinces()).thenReturn(provinces);
        when(openMeteoClient.fetchForecastForRun(provinces, RUN_TIME)).thenReturn(responses);

        when(weatherEventMapper.toForecastEvent(any(Province.class), any(OpenMeteoResponse.class),
                eq(RUN_TIME), eq(REQUEST_ID)))
                .thenThrow(new IllegalStateException("Forecast mapping failed"));

        consumer.consume(request);

        ArgumentCaptor<ModelRunFetchFailedEvent> failureCaptor = ArgumentCaptor
                .forClass(ModelRunFetchFailedEvent.class);

        verify(modelRunFetchFailedEventPublisher).publish(failureCaptor.capture());
        assertThat(failureCaptor.getValue().errorMessage()).contains("Forecast mapping failed");

        verifyNoInteractions(forecastWeatherEventPublisher);

        assertThat(counter("weather.forecast.fetch.failure")).isEqualTo(1);
        assertThat(counter("weather.forecast.records.fetched")).isEqualTo(81);
        assertThat(counter("weather.forecast.events.published")).isZero();
        assertThat(timerCount()).isEqualTo(1);
    }

    @Test
    void publishesFailureEventWhenForecastPublisherFails() {
        when(provinceLoader.loadProvinces()).thenReturn(provinces);
        when(openMeteoClient.fetchForecastForRun(provinces, RUN_TIME)).thenReturn(responses);

        when(weatherEventMapper.toForecastEvent(any(Province.class), any(OpenMeteoResponse.class),
                eq(RUN_TIME), eq(REQUEST_ID)))
                .thenAnswer(invocation -> createForecastEvent(invocation.getArgument(2), invocation.getArgument(3)));

        doThrow(new IllegalStateException("Forecast publisher unavailable"))
                .when(forecastWeatherEventPublisher).publish(any(ForecastWeatherEvent.class));

        consumer.consume(request);

        ArgumentCaptor<ModelRunFetchFailedEvent> failureCaptor = ArgumentCaptor
                .forClass(ModelRunFetchFailedEvent.class);

        verify(modelRunFetchFailedEventPublisher).publish(failureCaptor.capture());

        assertThat(failureCaptor.getValue().requestId()).isEqualTo(REQUEST_ID);
        assertThat(failureCaptor.getValue().runInitialisationTime()).isEqualTo(RUN_TIME);
        assertThat(failureCaptor.getValue().errorMessage()).contains("Forecast publisher unavailable");

        verify(forecastWeatherEventPublisher).publish(any(ForecastWeatherEvent.class));

        assertThat(counter("weather.forecast.fetch.failure")).isEqualTo(1);
        assertThat(counter("weather.forecast.records.fetched")).isEqualTo(81);
        assertThat(counter("weather.forecast.events.published")).isZero();
        assertThat(timerCount()).isEqualTo(1);
    }

    @Test
    void countsOnlySuccessfullyPublishedEventsWhenPublishingFailsPartway() {
        when(provinceLoader.loadProvinces()).thenReturn(provinces);
        when(openMeteoClient.fetchForecastForRun(provinces, RUN_TIME)).thenReturn(responses);

        when(weatherEventMapper.toForecastEvent(any(Province.class), any(OpenMeteoResponse.class),
                eq(RUN_TIME), eq(REQUEST_ID)))
                .thenAnswer(invocation -> createForecastEvent(invocation.getArgument(2), invocation.getArgument(3)));

        AtomicInteger publishAttempts = new AtomicInteger();

        doAnswer(invocation -> {
            if (publishAttempts.incrementAndGet() == 41) {
                throw new IllegalStateException("Publisher failed at event 41");
            }
            return null;
        }).when(forecastWeatherEventPublisher).publish(any(ForecastWeatherEvent.class));

        consumer.consume(request);

        verify(forecastWeatherEventPublisher, times(41))
                .publish(any(ForecastWeatherEvent.class));

        verify(modelRunFetchFailedEventPublisher).publish(any(ModelRunFetchFailedEvent.class));

        assertThat(counter("weather.forecast.fetch.success")).isZero();
        assertThat(counter("weather.forecast.fetch.failure")).isEqualTo(1);
        assertThat(counter("weather.forecast.records.fetched")).isEqualTo(81);
        assertThat(counter("weather.forecast.events.published")).isEqualTo(40);
        assertThat(timerCount()).isEqualTo(1);
    }

    @Test
    void propagatesAndLogsIdentifiersWhenFailurePublisherFails(CapturedOutput output) {
        when(provinceLoader.loadProvinces()).thenReturn(provinces);

        IllegalStateException fetchException = new IllegalStateException("Open-Meteo unavailable");
        IllegalStateException failurePublisherException = new IllegalStateException("Failure publisher unavailable");

        when(openMeteoClient.fetchForecastForRun(provinces, RUN_TIME))
                .thenThrow(fetchException);

        doThrow(failurePublisherException)
                .when(modelRunFetchFailedEventPublisher)
                .publish(any(ModelRunFetchFailedEvent.class));

        assertThatThrownBy(() -> consumer.consume(request))
                .isSameAs(failurePublisherException);

        ArgumentCaptor<ModelRunFetchFailedEvent> failureCaptor = ArgumentCaptor
                .forClass(ModelRunFetchFailedEvent.class);

        verify(modelRunFetchFailedEventPublisher).publish(failureCaptor.capture());

        assertThat(output.getOut())
                .contains("Failed to publish model run fetch failure event")
                .contains(failureCaptor.getValue().eventId().toString())
                .contains(REQUEST_ID.toString())
                .contains(RUN_TIME.toString());

        assertThat(counter("weather.forecast.fetch.failure")).isEqualTo(1);
        assertThat(timerCount()).isEqualTo(1);
    }

    @Test
    void rejectsNullRequestWithoutCallingDependencies() {
        assertThatThrownBy(() -> consumer.consume(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("request");

        verifyNoInteractions(provinceLoader, openMeteoClient, weatherEventMapper,
                forecastWeatherEventPublisher, modelRunFetchFailedEventPublisher);

        assertThat(counter("weather.forecast.fetch.failure")).isZero();
        assertThat(timerCount()).isZero();
    }

    @Test
    void rejectsMalformedRequestWithoutPublishingFailureEvent() {
        ModelRunFetchRequest malformedRequest = mock(ModelRunFetchRequest.class);
        when(malformedRequest.requestId()).thenReturn(REQUEST_ID);

        assertThatThrownBy(() -> consumer.consume(malformedRequest))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("required fields");

        verifyNoInteractions(provinceLoader, openMeteoClient, weatherEventMapper,
                forecastWeatherEventPublisher, modelRunFetchFailedEventPublisher);

        assertThat(counter("weather.forecast.fetch.failure")).isZero();
        assertThat(timerCount()).isZero();
    }

    @Test
    void publishesFailureWhenApiResponseCountDoesNotMatchProvinceCount() {
        when(provinceLoader.loadProvinces()).thenReturn(provinces);
        when(openMeteoClient.fetchForecastForRun(provinces, RUN_TIME))
                .thenReturn(responses.subList(0, 80));

        consumer.consume(request);

        ArgumentCaptor<ModelRunFetchFailedEvent> failureCaptor = ArgumentCaptor
                .forClass(ModelRunFetchFailedEvent.class);

        verify(modelRunFetchFailedEventPublisher).publish(failureCaptor.capture());
        assertThat(failureCaptor.getValue().errorMessage()).contains("response count");

        verifyNoInteractions(weatherEventMapper, forecastWeatherEventPublisher);

        assertThat(counter("weather.forecast.fetch.failure")).isEqualTo(1);
        assertThat(counter("weather.forecast.records.fetched")).isZero();
        assertThat(counter("weather.forecast.events.published")).isZero();
        assertThat(timerCount()).isEqualTo(1);
    }

    private double counter(String name) {
        return meterRegistry.get(name).counter().count();
    }

    private long timerCount() {
        return meterRegistry.get("weather.forecast.fetch.duration").timer().count();
    }

    private List<Province> createProvinces() {
        List<Province> result = new ArrayList<>(81);

        for (int i = 1; i <= 81; i++) {
            Province province = new Province();
            province.setPlateCode(i);
            province.setName("Province " + i);
            province.setLatitude(10.0 + i);
            province.setLongitude(20.0 + i);
            result.add(province);
        }

        return result;
    }

    private List<OpenMeteoResponse> createResponses() {
        List<OpenMeteoResponse> result = new ArrayList<>(81);

        for (int i = 0; i < 81; i++) {
            result.add(new OpenMeteoResponse());
        }

        return result;
    }

    private ForecastWeatherEvent createForecastEvent(Instant runTime, UUID requestId) {
        return new ForecastWeatherEvent(
                UUID.randomUUID(),
                "weather.forecast.created",
                1,
                Instant.now(),
                "weather-collector-service",
                requestId,
                runTime,
                null);
    }
}
