package com.example.weatherpersistence.dto;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WeatherEventJsonContractTest {

    private final JacksonJsonMessageConverter converter = createConverter();

    @Test
    void currentEventJsonMatchesCollectorContractAndOmitsRunTime() throws Exception {
        CurrentWeatherEvent event = new CurrentWeatherEvent(
                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                "weather.current.created",
                1,
                Instant.parse("2026-12-11T09:00:00Z"),
                "weather-collector-service",
                currentPayload());

        Message message = converter.toMessage(event, new MessageProperties());
        String json = new String(message.getBody(), java.nio.charset.StandardCharsets.UTF_8);
        CurrentWeatherEvent decoded = (CurrentWeatherEvent) converter.fromMessage(message, CurrentWeatherEvent.class);

        assertThat(json).contains("\"current\"", "\"temperature2m\":18.5", "\"currentUnits\"")
                .doesNotContain("runInitialisationTime", "modelName", "hourlyForecast");
        assertThat(decoded).isEqualTo(event);
    }

    @Test
    void forecastEventJsonRoundTripsRunTimeAndHourlyPayload() throws Exception {
        ForecastWeatherEvent event = new ForecastWeatherEvent(
                UUID.fromString("00000000-0000-0000-0000-000000000002"),
                "weather.forecast.created",
                1,
                Instant.parse("2026-12-11T09:00:00Z"),
                "weather-collector-service",
                UUID.fromString("10000000-0000-0000-0000-000000000001"),
                Instant.parse("2026-12-11T06:00:00Z"),
                new ForecastWeatherPayload(
                        currentPayload().province(), 39.9, 32.8, 900.0, 1.2,
                        "Europe/Istanbul", "GMT+3", 10800,
                        List.of(weatherRecord("2026-12-11T10:00", 17.0)),
                        Map.of("temperature_2m", "°C")));

        Message message = converter.toMessage(event, new MessageProperties());
        String json = new String(message.getBody(), java.nio.charset.StandardCharsets.UTF_8);
        ForecastWeatherEvent decoded = (ForecastWeatherEvent) converter.fromMessage(message, ForecastWeatherEvent.class);

        assertThat(json).contains("\"requestId\":\"10000000-0000-0000-0000-000000000001\"",
                "\"runInitialisationTime\":\"2026-12-11T06:00:00Z\"",
                "\"hourlyForecast\":[", "\"hourlyUnits\"")
                .doesNotContain("modelName", "\"current\":");
        assertThat(decoded).isEqualTo(event);
    }

    @Test
    void forecastEventRejectsNullRunTimeDuringJsonDeserialization() {
        String json = """
                {"eventId":"00000000-0000-0000-0000-000000000002",
                 "eventType":"weather.forecast.created","schemaVersion":1,
                 "occurredAt":"2026-12-11T09:00:00Z","source":"weather-collector-service",
                 "requestId":"10000000-0000-0000-0000-000000000001",
                 "runInitialisationTime":null,"payload":null}
                """;

        Message message = new Message(json.getBytes(java.nio.charset.StandardCharsets.UTF_8), new MessageProperties());
        message.getMessageProperties().setHeader("__TypeId__", ForecastWeatherEvent.class.getName());
        assertThatThrownBy(() -> converter.fromMessage(message, ForecastWeatherEvent.class))
                .isInstanceOf(RuntimeException.class);
    }

    private JacksonJsonMessageConverter createConverter() {
        return new JacksonJsonMessageConverter("com.example.weatherpersistence.dto");
    }

    private CurrentWeatherPayload currentPayload() {
        return new CurrentWeatherPayload(
                new ProvinceInfo(6, "Ankara", 39.9, 32.8),
                39.9, 32.8, 900.0, 1.2,
                "Europe/Istanbul", "GMT+3", 10800,
                weatherRecord("2026-12-11T09:00", 18.5),
                Map.of("temperature_2m", "°C"));
    }

    private WeatherRecord weatherRecord(String time, Double temperature) {
        return new WeatherRecord(
                time, 900, temperature, 60.0, temperature, 0.0, 0.0, 0.0,
                2, 20.0, 1010.0, 5.0, 180.0, 8.0);
    }
}
