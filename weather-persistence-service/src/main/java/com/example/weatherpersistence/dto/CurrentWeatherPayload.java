package com.example.weatherpersistence.dto;

import java.util.Map;

public record CurrentWeatherPayload(
        ProvinceInfo province,
        Double responseLatitude,
        Double responseLongitude,
        Double elevation,
        Double generationTimeMs,
        String timezone,
        String timezoneAbbreviation,
        Integer utcOffsetSeconds,
        WeatherRecord current,
        Map<String, String> currentUnits) {
}
