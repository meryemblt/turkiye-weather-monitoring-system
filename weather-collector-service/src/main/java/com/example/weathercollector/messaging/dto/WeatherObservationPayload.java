package com.example.weathercollector.messaging.dto;

import java.util.List;
import java.util.Map;

public record WeatherObservationPayload(
        ProvinceInfo province,

        Double responseLatitude,
        Double responseLongitude,
        Double elevation,
        Double generationTimeMs,

        String timezone,
        String timezoneAbbreviation,
        Integer utcOffsetSeconds,

        WeatherRecord current,

        List<WeatherRecord> hourlyForecast,

        Map<String, String> currentUnits,
        Map<String, String> hourlyUnits) {
}