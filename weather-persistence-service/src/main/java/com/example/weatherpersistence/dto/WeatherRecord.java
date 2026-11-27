package com.example.weatherpersistence.dto;

public record WeatherRecord(
                String time,
                Integer interval,
                Double temperature2m,
                Double relativeHumidity2m,
                Double apparentTemperature,
                Double precipitation,
                Double rain,
                Double snowfall,
                Integer weatherCode,
                Double cloudCover,
                Double pressureMsl,
                Double windSpeed10m,
                Double windDirection10m,
                Double windGusts10m) {
}