package com.example.weatherpersistence.repository;

import com.example.weatherpersistence.dto.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class WeatherObservationRepositoryIntegrationTest {

        @Autowired
        private WeatherObservationRepository repository;

        @Autowired
        private NamedParameterJdbcTemplate jdbcTemplate;

        @Test
        void savesObservationAndIgnoresDuplicateEvent() {

                UUID eventId = UUID.randomUUID();

                try {
                        WeatherObservationEvent event = createEvent(eventId, "2026-11-27T11:00");

                        // First insertion
                        assertTrue(repository.save(event));

                        // Duplicate insertion
                        assertFalse(repository.save(event));

                        // Verify database records
                        assertEquals(
                                        1L,
                                        countRows("weather_event", eventId));

                        assertEquals(
                                        1L,
                                        countRows("current_weather", eventId));

                        assertEquals(
                                        2L,
                                        countRows("hourly_forecast", eventId));

                        // Verify JSONB
                        String temperatureUnit = jdbcTemplate.queryForObject(
                                        """
                                                        SELECT current_units ->> 'temperature_2m'
                                                        FROM weather_event
                                                        WHERE event_id = :eventId
                                                        """,
                                        new MapSqlParameterSource("eventId", eventId),
                                        String.class);

                        assertEquals("°C", temperatureUnit);

                } finally {
                        deleteEvent(eventId);
                }
        }

        @Test
        void rollsBackTransactionWhenHourlyTimestampIsInvalid() {

                UUID eventId = UUID.randomUUID();

                try {
                        WeatherObservationEvent event = createEvent(eventId, "invalid-time");

                        assertThrows(
                                        DateTimeParseException.class,
                                        () -> repository.save(event));

                        // All inserts must be rolled back
                        assertEquals(
                                        0L,
                                        countRows("weather_event", eventId));

                        assertEquals(
                                        0L,
                                        countRows("current_weather", eventId));

                        assertEquals(
                                        0L,
                                        countRows("hourly_forecast", eventId));

                } finally {
                        deleteEvent(eventId);
                }
        }

        private WeatherObservationEvent createEvent(
                        UUID eventId,
                        String secondHourlyTime) {

                WeatherRecord current = new WeatherRecord(
                                "2026-11-27T10:00",
                                900,
                                12.5,
                                65.0,
                                11.8,
                                0.0,
                                0.0,
                                0.0,
                                3,
                                40.0,
                                1013.2,
                                8.2,
                                180.0,
                                12.0);

                WeatherRecord hourly1 = new WeatherRecord(
                                "2026-11-27T10:00",
                                null,
                                12.5, 65.0, 11.8,
                                0.0, 0.0, 0.0,
                                3, 40.0, 1013.2,
                                8.2, 180.0, 12.0);

                WeatherRecord hourly2 = new WeatherRecord(
                                secondHourlyTime,
                                null,
                                13.0, 60.0, 12.2,
                                0.0, 0.0, 0.0,
                                2, 35.0, 1012.8,
                                9.0, 185.0, 13.0);

                WeatherObservationPayload payload = new WeatherObservationPayload(
                                new ProvinceInfo(
                                                6,
                                                "Ankara",
                                                39.93,
                                                32.85),
                                39.92,
                                32.85,
                                890.0,
                                0.15,
                                "Europe/Istanbul",
                                "GMT+3",
                                10800,
                                current,
                                List.of(hourly1, hourly2),
                                Map.of("temperature_2m", "°C"),
                                Map.of("temperature_2m", "°C"));

                return new WeatherObservationEvent(
                                eventId,
                                "weather.observation.created",
                                1,
                                Instant.parse("2026-11-27T07:00:00Z"),
                                "weather-collector-service",
                                payload);
        }

        private long countRows(String table, UUID eventId) {

                // Table names are internal, fixed test values.
                String sql = "SELECT COUNT(*) FROM " + table
                                + " WHERE event_id = :eventId";

                Long count = jdbcTemplate.queryForObject(
                                sql,
                                new MapSqlParameterSource("eventId", eventId),
                                Long.class);

                return count;
        }

        private void deleteEvent(UUID eventId) {

                jdbcTemplate.update(
                                "DELETE FROM weather_event WHERE event_id = :eventId",
                                new MapSqlParameterSource("eventId", eventId));
        }
}