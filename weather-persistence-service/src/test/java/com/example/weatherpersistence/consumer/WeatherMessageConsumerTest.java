package com.example.weatherpersistence.consumer;

import com.example.weatherpersistence.dto.CurrentWeatherEvent;
import com.example.weatherpersistence.dto.CurrentWeatherPayload;
import com.example.weatherpersistence.dto.ForecastWeatherEvent;
import com.example.weatherpersistence.dto.ForecastWeatherPayload;
import com.example.weatherpersistence.dto.ProvinceInfo;
import com.example.weatherpersistence.dto.WeatherRecord;
import com.example.weatherpersistence.repository.WeatherObservationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class WeatherMessageConsumerTest {

    @Mock
    private WeatherObservationRepository repository;

    @InjectMocks
    private CurrentWeatherMessageConsumer currentConsumer;

    @InjectMocks
    private ForecastWeatherMessageConsumer forecastConsumer;

    @Test
    void currentEventCallsOnlyCurrentRepositoryMethod() {
        CurrentWeatherEvent event = currentEvent();
        when(repository.saveCurrent(event)).thenReturn(true);

        currentConsumer.consume(event);

        verify(repository).saveCurrent(event);
        verify(repository, never()).saveForecast(org.mockito.ArgumentMatchers.any());
        verifyNoMoreInteractions(repository);
    }

    @Test
    void forecastEventCallsOnlyForecastRepositoryMethod() {
        ForecastWeatherEvent event = forecastEvent();
        when(repository.saveForecast(event)).thenReturn(true);

        forecastConsumer.consume(event);

        verify(repository).saveForecast(event);
        verify(repository, never()).saveCurrent(org.mockito.ArgumentMatchers.any());
        verifyNoMoreInteractions(repository);
    }

    @Test
    void forecastPersistenceLogIncludesEventRequestRunAndProvince(CapturedOutput output) {
        ForecastWeatherEvent event = forecastEvent();
        when(repository.saveForecast(event)).thenReturn(true);
        Logger logger = (Logger) LoggerFactory.getLogger(ForecastWeatherMessageConsumer.class);
        Level previousLevel = logger.getLevel();
        logger.setLevel(Level.DEBUG);

        try {
            forecastConsumer.consume(event);
        } finally {
            logger.setLevel(previousLevel);
        }

        assertThat(output.getOut()).contains("Forecast weather event saved")
                .contains("Event ID: " + event.eventId())
                .contains("Request ID: " + event.requestId())
                .contains("Run: " + event.runInitialisationTime())
                .contains("Province: Ankara");
    }

    @Test
    void forecastDatabaseFailureLogIncludesCorrelationIdentifiers(CapturedOutput output) {
        ForecastWeatherEvent event = forecastEvent();
        when(repository.saveForecast(event)).thenThrow(new IllegalStateException("database unavailable"));

        assertThrows(IllegalStateException.class, () -> forecastConsumer.consume(event));

        assertThat(output.getOut()).contains("Failed to persist forecast weather event")
                .contains("Event ID: " + event.eventId())
                .contains("Request ID: " + event.requestId())
                .contains("Run: " + event.runInitialisationTime())
                .contains("Province: Ankara");
    }

    @Test
    void rejectsInvalidCurrentEventWithoutCallingRepository() {
        assertThrows(IllegalArgumentException.class, () -> currentConsumer.consume(null));
        assertThrows(IllegalArgumentException.class, () -> currentConsumer.consume(
                new CurrentWeatherEvent(UUID.randomUUID(), "weather.forecast.created", 1,
                        Instant.now(), "test", currentEvent().payload())));
        verifyNoMoreInteractions(repository);
    }

    @Test
    void rejectsInvalidForecastEventsWithoutCallingRepository() {
        assertThrows(IllegalArgumentException.class, () -> forecastConsumer.consume(null));
        assertThrows(IllegalArgumentException.class, () -> forecastConsumer.consume(
                new ForecastWeatherEvent(UUID.randomUUID(), "weather.current.created", 1,
                        Instant.now(), "test", UUID.randomUUID(), Instant.now(), forecastEvent().payload())));
        verifyNoMoreInteractions(repository);
    }

    private CurrentWeatherEvent currentEvent() {
        return new CurrentWeatherEvent(
                UUID.randomUUID(), "weather.current.created", 1, Instant.now(), "collector",
                new CurrentWeatherPayload(province(), 39.9, 32.8, 900.0, 1.2,
                        "Europe/Istanbul", "GMT+3", 10800, weatherRecord(), Map.of()));
    }

    private ForecastWeatherEvent forecastEvent() {
        return new ForecastWeatherEvent(
                UUID.randomUUID(), "weather.forecast.created", 1, Instant.now(), "collector",
                UUID.randomUUID(),
                Instant.parse("2026-12-11T06:00:00Z"),
                new ForecastWeatherPayload(province(), 39.9, 32.8, 900.0, 1.2,
                        "Europe/Istanbul", "GMT+3", 10800, List.of(weatherRecord()), Map.of()));
    }

    private ProvinceInfo province() {
        return new ProvinceInfo(6, "Ankara", 39.9, 32.8);
    }

    private WeatherRecord weatherRecord() {
        return new WeatherRecord("2026-12-11T09:00", 900, 18.0, 60.0, 17.0,
                0.0, 0.0, 0.0, 2, 20.0, 1010.0, 5.0, 180.0, 8.0);
    }
}
