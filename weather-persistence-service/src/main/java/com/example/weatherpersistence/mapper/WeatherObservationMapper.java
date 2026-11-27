package com.example.weatherpersistence.mapper;

import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.Instant;

import java.util.Map;

@Component
public class WeatherObservationMapper {

    private final JsonMapper jsonMapper;

    public WeatherObservationMapper(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    // Convert Open-Meteo local time into database timestamp
    public OffsetDateTime toDatabaseTimestamp(
            String localTime,
            String timezone) {

        if (localTime == null || timezone == null) {
            throw new IllegalArgumentException(
                    "Time and timezone cannot be null.");
        }

        return LocalDateTime.parse(localTime)
                .atZone(ZoneId.of(timezone))
                .toOffsetDateTime();
    }

    // Convert event creation time to UTC
    public OffsetDateTime toDatabaseTimestamp(Instant instant) {

        if (instant == null) {
            throw new IllegalArgumentException(
                    "Event timestamp cannot be null.");
        }

        return instant.atOffset(ZoneOffset.UTC);
    }

    // Convert Java Map into JSON
    public String toJson(Map<String, String> values) {

        if (values == null) {
            return null;
        }

        return jsonMapper.writeValueAsString(values);
    }
}