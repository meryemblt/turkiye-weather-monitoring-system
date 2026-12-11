package com.example.weatherpersistence.repository;

import com.example.weatherpersistence.dto.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class WeatherObservationRepositoryIntegrationTest {

        @Autowired
        private WeatherObservationRepository repository;

        @Autowired
        private ModelRunIngestionRepository modelRunRepository;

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

        @Test
        void savesCurrentEventOnlyToCurrentWeatherAndIgnoresDuplicate() {
                UUID eventId = UUID.randomUUID();
                try {
                        CurrentWeatherEvent event = createCurrentEvent(eventId, "2026-11-27T10:00");

                        assertTrue(repository.saveCurrent(event));
                        assertFalse(repository.saveCurrent(event));

                        assertEquals(1L, countRows("weather_event", eventId));
                        assertEquals(1L, countRows("current_weather", eventId));
                        assertEquals(0L, countRows("hourly_forecast", eventId));
                        assertNull(jdbcTemplate.queryForObject(
                                        "SELECT run_initialisation_time FROM weather_event WHERE event_id = :eventId",
                                        new MapSqlParameterSource("eventId", eventId),
                                        java.time.OffsetDateTime.class));
                } finally {
                        deleteEvent(eventId);
                }
        }

        @Test
        void currentEventsDoNotAffectForecastProvinceCounterOrUniqueness() {
                Instant runTime = createFetchingRun();
                UUID firstId = UUID.randomUUID();
                UUID secondId = UUID.randomUUID();
                try {
                        assertTrue(repository.saveCurrent(createCurrentEvent(firstId, "2026-11-27T10:00")));
                        assertTrue(repository.saveCurrent(createCurrentEvent(secondId, "2026-11-27T10:15")));
                        assertEquals(0, persistedProvinceCount(runTime));
                        assertNull(jdbcTemplate.queryForObject(
                                        "SELECT run_initialisation_time FROM weather_event WHERE event_id = :eventId",
                                        new MapSqlParameterSource("eventId", firstId),
                                        java.time.OffsetDateTime.class));
                } finally {
                        deleteEvent(firstId);
                        deleteEvent(secondId);
                        deleteRun(runTime);
                }
        }

        @Test
        void savesForecastEventOnlyToHourlyForecastAndIgnoresDuplicate() {
                UUID eventId = UUID.randomUUID();
                Instant runTime = createFetchingRun();
                try {
                        ForecastWeatherEvent event = createForecastEvent(eventId, "2026-11-27T10:00", runTime, 6);

                        assertTrue(repository.saveForecast(event));
                        assertFalse(repository.saveForecast(event));

                        assertEquals(1L, countRows("weather_event", eventId));
                        assertEquals(0L, countRows("current_weather", eventId));
                        assertEquals(1L, countRows("hourly_forecast", eventId));
                        assertEquals(runTime.atOffset(java.time.ZoneOffset.UTC), jdbcTemplate.queryForObject(
                                        "SELECT run_initialisation_time FROM weather_event WHERE event_id = :eventId",
                                        new MapSqlParameterSource("eventId", eventId),
                                        java.time.OffsetDateTime.class));
                        assertEquals(1, persistedProvinceCount(runTime));
                } finally {
                        deleteEvent(eventId);
                        deleteRun(runTime);
                }
        }

        @Test
        void sameRunAndProvinceWithDifferentEventIdIsIgnoredByUniqueIndex() {
                Instant runTime = createFetchingRun();
                UUID firstId = UUID.randomUUID();
                UUID repeatedId = UUID.randomUUID();
                try {
                        assertTrue(repository.saveForecast(
                                        createForecastEvent(firstId, "2026-11-27T10:00", runTime, 6)));
                        assertFalse(repository.saveForecast(
                                        createForecastEvent(repeatedId, "2026-11-27T10:00", runTime, 6)));
                        assertEquals(1, persistedProvinceCount(runTime));
                        assertEquals(1L, countForecastEvents(runTime, 6));
                        assertEquals(1L, countRows("weather_event", firstId));
                        assertEquals(1L, countRows("hourly_forecast", firstId));
                        assertEquals(0, countRows("weather_event", repeatedId));
                        assertEquals(0, countRows("hourly_forecast", repeatedId));
                } finally {
                        deleteEvent(firstId);
                        deleteEvent(repeatedId);
                        deleteRun(runTime);
                }
        }

        @Test
        void staleFetchRequestDoesNotWriteForecastOrIncrementCounter() {
                Instant runTime = createFetchingRun();
                UUID eventId = UUID.randomUUID();
                UUID activeRequestId = activeRequestId(runTime);
                try {
                        ForecastWeatherEvent staleEvent = createForecastEvent(
                                        eventId, "2026-11-27T10:00", runTime, 6, UUID.randomUUID());

                        assertFalse(repository.saveForecast(staleEvent));
                        assertEquals(0L, countRows("weather_event", eventId));
                        assertEquals(0L, countRows("hourly_forecast", eventId));
                        assertEquals(0, persistedProvinceCount(runTime));
                        assertEquals(activeRequestId, activeRequestId(runTime));
                } finally {
                        deleteEvent(eventId);
                        deleteRun(runTime);
                }
        }

        @Test
        void forecastEventRejectsNullRunTime() {
                assertThrows(NullPointerException.class, () -> new ForecastWeatherEvent(
                                UUID.randomUUID(), "weather.forecast.created", 1,
                                Instant.parse("2026-11-27T07:00:00Z"), "weather-collector-service",
                                UUID.randomUUID(), null, createForecastPayload("2026-11-27T10:00", 6)));
        }

        @Test
        void rollsBackForecastEventWhenHourlyTimestampIsInvalid() {
                UUID eventId = UUID.randomUUID();
                Instant runTime = createFetchingRun();
                try {
                        ForecastWeatherEvent event = createForecastEvent(eventId, "invalid-time", runTime, 6);

                        assertThrows(DateTimeParseException.class, () -> repository.saveForecast(event));
                        assertEquals(0L, countRows("weather_event", eventId));
                        assertEquals(0L, countRows("hourly_forecast", eventId));
                        assertEquals(0L, countRows("current_weather", eventId));
                        assertEquals(0, persistedProvinceCount(runTime));
                } finally {
                        deleteEvent(eventId);
                        deleteRun(runTime);
                }
        }

        @Test
        void marksRunPersistedAfterAll81ForecastProvincesAreSaved() {
                Instant runTime = createFetchingRun();
                List<UUID> eventIds = new java.util.ArrayList<>();
                try {
                        for (int plateCode = 1; plateCode <= 81; plateCode++) {
                                UUID eventId = UUID.randomUUID();
                                eventIds.add(eventId);
                                assertTrue(repository.saveForecast(createForecastEvent(
                                                eventId, "2026-11-27T10:00", runTime, plateCode)));
                        }
                        assertEquals(81, persistedProvinceCount(runTime));
                        assertEquals("PERSISTED", jdbcTemplate.queryForObject(
                                        "SELECT status FROM model_run_ingestion WHERE run_initialisation_time = :runTime",
                                        new MapSqlParameterSource("runTime", runTime.atOffset(java.time.ZoneOffset.UTC)),
                                        String.class));
                        assertNull(activeRequestId(runTime));
                } finally {
                        eventIds.forEach(this::deleteEvent);
                        deleteRun(runTime);
                }
        }

        private CurrentWeatherEvent createCurrentEvent(UUID eventId, String currentTime) {
                return new CurrentWeatherEvent(
                                eventId, "weather.current.created", 1,
                                Instant.parse("2026-11-27T07:00:00Z"), "weather-collector-service",
                                new CurrentWeatherPayload(
                                                new ProvinceInfo(6, "Ankara", 39.93, 32.85),
                                                39.92, 32.85, 890.0, 0.15,
                                                "Europe/Istanbul", "GMT+3", 10800,
                                                createCurrentRecord(currentTime),
                                                Map.of("temperature_2m", "°C")));
        }

        private ForecastWeatherEvent createForecastEvent(
                        UUID eventId, String forecastTime, Instant runInitialisationTime, int plateCode) {
                return createForecastEvent(eventId, forecastTime, runInitialisationTime, plateCode,
                                activeRequestId(runInitialisationTime));
        }

        private ForecastWeatherEvent createForecastEvent(
                        UUID eventId, String forecastTime, Instant runInitialisationTime, int plateCode,
                        UUID requestId) {
                return new ForecastWeatherEvent(
                                eventId, "weather.forecast.created", 1,
                                Instant.parse("2026-11-27T07:00:00Z"), "weather-collector-service",
                                requestId,
                                runInitialisationTime,
                                createForecastPayload(forecastTime, plateCode));
        }

        private ForecastWeatherPayload createForecastPayload(String forecastTime, int plateCode) {
                WeatherRecord forecast = new WeatherRecord(
                                forecastTime, null, 12.5, 65.0, 11.8, 0.0, 0.0, 0.0,
                                3, 40.0, 1013.2, 8.2, 180.0, 12.0);
                return new ForecastWeatherPayload(
                                new ProvinceInfo(plateCode, "Province " + plateCode, 39.93, 32.85),
                                39.92, 32.85, 890.0, 0.15,
                                "Europe/Istanbul", "GMT+3", 10800,
                                List.of(forecast), Map.of("temperature_2m", "°C"));
        }

        private WeatherRecord createCurrentRecord(String time) {
                return new WeatherRecord(
                                time, 900, 12.5, 65.0, 11.8, 0.0, 0.0, 0.0,
                                3, 40.0, 1013.2, 8.2, 180.0, 12.0);
        }

        private Instant createFetchingRun() {
                Instant runTime = Instant.now().minusSeconds(4 * 3600L).truncatedTo(ChronoUnit.MICROS);
                Instant availableAt = runTime.plusSeconds(600);
                assertTrue(modelRunRepository.registerRun(runTime, availableAt, Instant.now().minusSeconds(60)));
                assertTrue(modelRunRepository.claimRunForFetching(runTime, Instant.now(), UUID.randomUUID()));
                return runTime;
        }

        private UUID activeRequestId(Instant runTime) {
                return jdbcTemplate.queryForObject(
                                "SELECT active_request_id FROM model_run_ingestion WHERE run_initialisation_time = :runTime",
                                new MapSqlParameterSource("runTime", runTime.atOffset(java.time.ZoneOffset.UTC)),
                                UUID.class);
        }

        private int persistedProvinceCount(Instant runTime) {
                return jdbcTemplate.queryForObject(
                                "SELECT persisted_province_count::integer FROM model_run_ingestion "
                                                + "WHERE run_initialisation_time = :runTime",
                                new MapSqlParameterSource("runTime", runTime.atOffset(java.time.ZoneOffset.UTC)),
                                Integer.class);
        }

        private long countForecastEvents(Instant runTime, int plateCode) {
                return jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM weather_event "
                                                + "WHERE event_type = 'weather.forecast.created' "
                                                + "AND run_initialisation_time = :runTime AND plate_code = :plateCode",
                                new MapSqlParameterSource()
                                                .addValue("runTime", runTime.atOffset(java.time.ZoneOffset.UTC))
                                                .addValue("plateCode", plateCode),
                                Long.class);
        }

        private void deleteRun(Instant runTime) {
                jdbcTemplate.update("DELETE FROM model_run_ingestion WHERE run_initialisation_time = :runTime",
                                new MapSqlParameterSource("runTime", runTime.atOffset(java.time.ZoneOffset.UTC)));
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
