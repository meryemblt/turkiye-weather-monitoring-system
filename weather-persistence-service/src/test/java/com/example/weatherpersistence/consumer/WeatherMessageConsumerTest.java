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
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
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
