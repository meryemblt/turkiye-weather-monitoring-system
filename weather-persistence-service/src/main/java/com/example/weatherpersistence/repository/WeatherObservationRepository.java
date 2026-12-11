package com.example.weatherpersistence.repository;

import com.example.weatherpersistence.dto.CurrentWeatherEvent;
import com.example.weatherpersistence.dto.CurrentWeatherPayload;
import com.example.weatherpersistence.dto.ForecastWeatherEvent;
import com.example.weatherpersistence.dto.ForecastWeatherPayload;
import com.example.weatherpersistence.dto.ProvinceInfo;
import com.example.weatherpersistence.dto.WeatherObservationEvent;
import com.example.weatherpersistence.dto.WeatherObservationPayload;
import com.example.weatherpersistence.dto.WeatherRecord;
import com.example.weatherpersistence.mapper.WeatherObservationMapper;
import com.example.weatherpersistence.repository.ModelRunIngestionRepository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
public class WeatherObservationRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final WeatherObservationMapper mapper;
    private final ModelRunIngestionRepository modelRunRepository;

    public WeatherObservationRepository(
            NamedParameterJdbcTemplate jdbcTemplate,
            WeatherObservationMapper mapper,
            ModelRunIngestionRepository modelRunRepository) {

        this.jdbcTemplate = jdbcTemplate;
        this.mapper = mapper;
        this.modelRunRepository = modelRunRepository;
    }

    private static final String INSERT_EVENT = """
            INSERT INTO weather_event (
                event_id,
                event_type,
                schema_version,
                occurred_at,
                source,
                run_initialisation_time,
                plate_code,
                province_name,
                requested_latitude,
                requested_longitude,
                response_latitude,
                response_longitude,
                elevation,
                generation_time_ms,
                timezone,
                timezone_abbreviation,
                utc_offset_seconds,
                current_units,
                hourly_units
            )
            VALUES (
                :eventId,
                :eventType,
                :schemaVersion,
                :occurredAt,
                :source,
                :runInitialisationTime,
                :plateCode,
                :provinceName,
                :requestedLatitude,
                :requestedLongitude,
                :responseLatitude,
                :responseLongitude,
                :elevation,
                :generationTimeMs,
                :timezone,
                :timezoneAbbreviation,
                :utcOffsetSeconds,
                CAST(:currentUnits AS jsonb),
                CAST(:hourlyUnits AS jsonb)
            )
            ON CONFLICT DO NOTHING
            """;

    private static final String INSERT_CURRENT = """
            INSERT INTO current_weather (
                event_id,
                observed_at,
                interval_seconds,
                temperature_2m,
                relative_humidity_2m,
                apparent_temperature,
                precipitation,
                rain,
                snowfall,
                weather_code,
                cloud_cover,
                pressure_msl,
                wind_speed_10m,
                wind_direction_10m,
                wind_gusts_10m
            )
            VALUES (
                :eventId,
                :observedAt,
                :intervalSeconds,
                :temperature2m,
                :relativeHumidity2m,
                :apparentTemperature,
                :precipitation,
                :rain,
                :snowfall,
                :weatherCode,
                :cloudCover,
                :pressureMsl,
                :windSpeed10m,
                :windDirection10m,
                :windGusts10m
            )
            """;

    private static final String INSERT_HOURLY = """
            INSERT INTO hourly_forecast (
                event_id,
                forecast_time,
                temperature_2m,
                relative_humidity_2m,
                apparent_temperature,
                precipitation,
                rain,
                snowfall,
                weather_code,
                cloud_cover,
                pressure_msl,
                wind_speed_10m,
                wind_direction_10m,
                wind_gusts_10m
            )
            VALUES (
                :eventId,
                :forecastTime,
                :temperature2m,
                :relativeHumidity2m,
                :apparentTemperature,
                :precipitation,
                :rain,
                :snowfall,
                :weatherCode,
                :cloudCover,
                :pressureMsl,
                :windSpeed10m,
                :windDirection10m,
                :windGusts10m
            )
            """;

    @Transactional
    public boolean save(WeatherObservationEvent event) {

        validateEvent(event);

        // 1. Save event metadata
        int inserted = jdbcTemplate.update(
                INSERT_EVENT,
                eventParameters(event));

        // Duplicate event: skip all child records
        if (inserted == 0) {
            return false;
        }

        // 2. Save current weather
        saveCurrentWeather(event);

        // 3. Save hourly forecasts
        saveHourlyForecast(event);

        return true;
    }

    private MapSqlParameterSource eventParameters(
            WeatherObservationEvent event) {

        WeatherObservationPayload payload = event.payload();

        return new MapSqlParameterSource()
                .addValue("eventId", event.eventId())
                .addValue("eventType", event.eventType())
                .addValue("schemaVersion", event.schemaVersion())
                .addValue("occurredAt", mapper.toDatabaseTimestamp(event.occurredAt()))
                .addValue("source", event.source())
                .addValue("runInitialisationTime", null)
                .addValue("plateCode", payload.province().plateCode())
                .addValue("provinceName", payload.province().name())
                .addValue("requestedLatitude", payload.province().latitude())
                .addValue("requestedLongitude", payload.province().longitude())
                .addValue("responseLatitude", payload.responseLatitude())
                .addValue("responseLongitude", payload.responseLongitude())
                .addValue("elevation", payload.elevation())
                .addValue("generationTimeMs", payload.generationTimeMs())
                .addValue("timezone", payload.timezone())
                .addValue("timezoneAbbreviation", payload.timezoneAbbreviation())
                .addValue("utcOffsetSeconds", payload.utcOffsetSeconds())
                .addValue("currentUnits", mapper.toJson(payload.currentUnits()))
                .addValue("hourlyUnits", mapper.toJson(payload.hourlyUnits()));
    }

    @Transactional
    public boolean saveCurrent(CurrentWeatherEvent event) {
        validateCurrentEvent(event);

        int inserted = jdbcTemplate.update(INSERT_EVENT, currentEventParameters(event));
        if (inserted == 0) {
            return false;
        }

        CurrentWeatherPayload payload = event.payload();
        WeatherRecord current = payload.current();
        MapSqlParameterSource params = currentParameters(event.eventId(), current, payload.timezone());
        jdbcTemplate.update(INSERT_CURRENT, params);
        return true;
    }

    @Transactional
    public boolean saveForecast(ForecastWeatherEvent event) {
        if (event == null) {
            throw new IllegalArgumentException("Invalid forecast weather event metadata.");
        }
        java.util.Objects.requireNonNull(
                event.runInitialisationTime(), "runInitialisationTime cannot be null");
        validateForecastEvent(event);

        // Lock the run and reject messages from stale fetch attempts before any insert.
        if (!modelRunRepository.lockActiveFetchRequest(
                event.runInitialisationTime(), event.requestId())) {
            return false;
        }

        int inserted = jdbcTemplate.update(INSERT_EVENT, forecastEventParameters(event));
        if (inserted == 0) {
            return false;
        }

        ForecastWeatherPayload payload = event.payload();
        saveHourlyForecast(event.eventId(), payload.timezone(), payload.hourlyForecast());
        if (!modelRunRepository.incrementPersistedProvinceCount(event.runInitialisationTime())) {
            throw new IllegalStateException("Could not increment persisted province count for forecast run.");
        }
        modelRunRepository.markPersisted(event.runInitialisationTime());
        return true;
    }

    private MapSqlParameterSource currentEventParameters(CurrentWeatherEvent event) {
        CurrentWeatherPayload payload = event.payload();
        return eventParameters(
                event.eventId(), event.eventType(), event.schemaVersion(), event.occurredAt(), event.source(),
                null, payload.province(), payload.responseLatitude(), payload.responseLongitude(),
                payload.elevation(), payload.generationTimeMs(), payload.timezone(),
                payload.timezoneAbbreviation(), payload.utcOffsetSeconds(), payload.currentUnits(), null);
    }

    private MapSqlParameterSource forecastEventParameters(ForecastWeatherEvent event) {
        ForecastWeatherPayload payload = event.payload();
        return eventParameters(
                event.eventId(), event.eventType(), event.schemaVersion(), event.occurredAt(), event.source(),
                mapper.toDatabaseTimestamp(event.runInitialisationTime()), payload.province(),
                payload.responseLatitude(), payload.responseLongitude(), payload.elevation(),
                payload.generationTimeMs(), payload.timezone(), payload.timezoneAbbreviation(),
                payload.utcOffsetSeconds(), null, payload.hourlyUnits());
    }

    private MapSqlParameterSource eventParameters(
            UUID eventId, String eventType, int schemaVersion, Instant occurredAt,
            String source, OffsetDateTime runInitialisationTime,
            ProvinceInfo province,
            Double responseLatitude, Double responseLongitude, Double elevation, Double generationTimeMs,
            String timezone, String timezoneAbbreviation, Integer utcOffsetSeconds,
            Map<String, String> currentUnits, Map<String, String> hourlyUnits) {

        return new MapSqlParameterSource()
                .addValue("eventId", eventId)
                .addValue("eventType", eventType)
                .addValue("schemaVersion", schemaVersion)
                .addValue("occurredAt", mapper.toDatabaseTimestamp(occurredAt))
                .addValue("source", source)
                .addValue("runInitialisationTime", runInitialisationTime)
                .addValue("plateCode", province.plateCode())
                .addValue("provinceName", province.name())
                .addValue("requestedLatitude", province.latitude())
                .addValue("requestedLongitude", province.longitude())
                .addValue("responseLatitude", responseLatitude)
                .addValue("responseLongitude", responseLongitude)
                .addValue("elevation", elevation)
                .addValue("generationTimeMs", generationTimeMs)
                .addValue("timezone", timezone)
                .addValue("timezoneAbbreviation", timezoneAbbreviation)
                .addValue("utcOffsetSeconds", utcOffsetSeconds)
                .addValue("currentUnits", mapper.toJson(currentUnits))
                .addValue("hourlyUnits", mapper.toJson(hourlyUnits));
    }

    private MapSqlParameterSource currentParameters(
            UUID eventId, WeatherRecord current, String timezone) {
        return new MapSqlParameterSource()
                .addValue("eventId", eventId)
                .addValue("observedAt", mapper.toDatabaseTimestamp(current.time(), timezone))
                .addValue("intervalSeconds", current.interval())
                .addValue("temperature2m", current.temperature2m())
                .addValue("relativeHumidity2m", current.relativeHumidity2m())
                .addValue("apparentTemperature", current.apparentTemperature())
                .addValue("precipitation", current.precipitation())
                .addValue("rain", current.rain())
                .addValue("snowfall", current.snowfall())
                .addValue("weatherCode", current.weatherCode())
                .addValue("cloudCover", current.cloudCover())
                .addValue("pressureMsl", current.pressureMsl())
                .addValue("windSpeed10m", current.windSpeed10m())
                .addValue("windDirection10m", current.windDirection10m())
                .addValue("windGusts10m", current.windGusts10m());
    }

    private void saveHourlyForecast(UUID eventId, String timezone, List<WeatherRecord> records) {
        if (records.isEmpty()) {
            return;
        }
        SqlParameterSource[] batch = records.stream()
                .map(record -> hourlyParameters(eventId, timezone, record))
                .toArray(SqlParameterSource[]::new);
        jdbcTemplate.batchUpdate(INSERT_HOURLY, batch);
    }

    private MapSqlParameterSource hourlyParameters(UUID eventId, String timezone, WeatherRecord record) {
        return new MapSqlParameterSource()
                .addValue("eventId", eventId)
                .addValue("forecastTime", mapper.toDatabaseTimestamp(record.time(), timezone))
                .addValue("temperature2m", record.temperature2m())
                .addValue("relativeHumidity2m", record.relativeHumidity2m())
                .addValue("apparentTemperature", record.apparentTemperature())
                .addValue("precipitation", record.precipitation())
                .addValue("rain", record.rain())
                .addValue("snowfall", record.snowfall())
                .addValue("weatherCode", record.weatherCode())
                .addValue("cloudCover", record.cloudCover())
                .addValue("pressureMsl", record.pressureMsl())
                .addValue("windSpeed10m", record.windSpeed10m())
                .addValue("windDirection10m", record.windDirection10m())
                .addValue("windGusts10m", record.windGusts10m());
    }

    private void validateCurrentEvent(CurrentWeatherEvent event) {
        if (event == null || event.eventId() == null || event.occurredAt() == null
                || event.source() == null || event.schemaVersion() <= 0
                || !"weather.current.created".equals(event.eventType())) {
            throw new IllegalArgumentException("Invalid current weather event metadata.");
        }
        if (event.payload() == null || event.payload().province() == null
                || event.payload().current() == null || event.payload().timezone() == null) {
            throw new IllegalArgumentException("Invalid current weather event payload.");
        }
    }

    private void validateForecastEvent(ForecastWeatherEvent event) {
        if (event == null || event.eventId() == null || event.occurredAt() == null
                || event.source() == null || event.schemaVersion() <= 0
                || !"weather.forecast.created".equals(event.eventType())
                || event.requestId() == null) {
            throw new IllegalArgumentException("Invalid forecast weather event metadata.");
        }
        if (event.payload() == null || event.payload().province() == null
                || event.payload().hourlyForecast() == null || event.payload().timezone() == null) {
            throw new IllegalArgumentException("Invalid forecast weather event payload.");
        }
    }

    private void saveCurrentWeather(WeatherObservationEvent event) {

        WeatherObservationPayload payload = event.payload();
        WeatherRecord current = payload.current();

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("eventId", event.eventId())
                .addValue("observedAt", mapper.toDatabaseTimestamp(current.time(), payload.timezone()))
                .addValue("intervalSeconds", current.interval())
                .addValue("temperature2m", current.temperature2m())
                .addValue("relativeHumidity2m", current.relativeHumidity2m())
                .addValue("apparentTemperature", current.apparentTemperature())
                .addValue("precipitation", current.precipitation())
                .addValue("rain", current.rain())
                .addValue("snowfall", current.snowfall())
                .addValue("weatherCode", current.weatherCode())
                .addValue("cloudCover", current.cloudCover())
                .addValue("pressureMsl", current.pressureMsl())
                .addValue("windSpeed10m", current.windSpeed10m())
                .addValue("windDirection10m", current.windDirection10m())
                .addValue("windGusts10m", current.windGusts10m());

        jdbcTemplate.update(INSERT_CURRENT, params);
    }

    private void saveHourlyForecast(WeatherObservationEvent event) {

        WeatherObservationPayload payload = event.payload();

        if (payload.hourlyForecast().isEmpty()) {
            return;
        }

        SqlParameterSource[] batch = payload.hourlyForecast()
                .stream()
                .map(record -> hourlyParameters(event, record))
                .toArray(SqlParameterSource[]::new);

        jdbcTemplate.batchUpdate(INSERT_HOURLY, batch);
    }

    private MapSqlParameterSource hourlyParameters(
            WeatherObservationEvent event,
            WeatherRecord record) {

        return new MapSqlParameterSource()
                .addValue("eventId", event.eventId())
                .addValue("forecastTime", mapper.toDatabaseTimestamp(record.time(), event.payload().timezone()))
                .addValue("temperature2m", record.temperature2m())
                .addValue("relativeHumidity2m", record.relativeHumidity2m())
                .addValue("apparentTemperature", record.apparentTemperature())
                .addValue("precipitation", record.precipitation())
                .addValue("rain", record.rain())
                .addValue("snowfall", record.snowfall())
                .addValue("weatherCode", record.weatherCode())
                .addValue("cloudCover", record.cloudCover())
                .addValue("pressureMsl", record.pressureMsl())
                .addValue("windSpeed10m", record.windSpeed10m())
                .addValue("windDirection10m", record.windDirection10m())
                .addValue("windGusts10m", record.windGusts10m());
    }

    private void validateEvent(WeatherObservationEvent event) {

        if (event == null
                || event.eventId() == null
                || event.eventType() == null
                || event.occurredAt() == null
                || event.source() == null
                || event.schemaVersion() <= 0) {

            throw new IllegalArgumentException("Invalid weather event metadata.");
        }

        if (event.payload() == null
                || event.payload().province() == null
                || event.payload().current() == null
                || event.payload().timezone() == null
                || event.payload().hourlyForecast() == null) {

            throw new IllegalArgumentException("Invalid weather event payload.");
        }
    }
}
