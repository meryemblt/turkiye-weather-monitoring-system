package com.example.weathercollector.messaging.dto;

import java.util.List;
import java.util.Map;

public record ForecastWeatherPayload(
        ProvinceInfo province,
        Double responseLatitude,
        Double responseLongitude,
        Double elevation,
        Double generationTimeMs,
        String timezone,
        String timezoneAbbreviation,
        Integer utcOffsetSeconds,
        List<WeatherRecord> hourlyForecast,
        Map<String, String> hourlyUnits) {
}
