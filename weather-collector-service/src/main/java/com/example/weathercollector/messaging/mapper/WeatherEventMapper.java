package com.example.weathercollector.messaging.mapper;

import com.example.weathercollector.dto.CurrentWeatherDto;
import com.example.weathercollector.dto.HourlyWeatherDto;
import com.example.weathercollector.dto.OpenMeteoResponse;
import com.example.weathercollector.messaging.dto.ProvinceInfo;
import com.example.weathercollector.messaging.dto.WeatherObservationEvent;
import com.example.weathercollector.messaging.dto.WeatherObservationPayload;
import com.example.weathercollector.messaging.dto.WeatherRecord;
import com.example.weathercollector.province.Province;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

@Component
public class WeatherEventMapper {

    public WeatherObservationEvent toEvent(
            Province province,
            OpenMeteoResponse response) {

        validateInput(province, response);

        CurrentWeatherDto current = response.getCurrent();
        HourlyWeatherDto hourly = response.getHourly();

        WeatherRecord currentRecord = mapCurrentWeather(current);

        List<WeatherRecord> hourlyRecords = mapHourlyWeather(hourly);

        ProvinceInfo provinceInfo = new ProvinceInfo(
                province.getPlateCode(),
                province.getName(),
                province.getLatitude(),
                province.getLongitude());

        WeatherObservationPayload payload = new WeatherObservationPayload(
                provinceInfo,

                response.getLatitude(),
                response.getLongitude(),
                response.getElevation(),
                response.getGenerationtimeMs(),

                response.getTimezone(),
                response.getTimezoneAbbreviation(),
                response.getUtcOffsetSeconds(),

                currentRecord,
                hourlyRecords,

                response.getCurrentUnits(),
                response.getHourlyUnits());

        return new WeatherObservationEvent(
                UUID.randomUUID(),
                "weather.observation.created",
                1,
                Instant.now(),
                "weather-collector-service",
                payload);
    }

    private WeatherRecord mapCurrentWeather(
            CurrentWeatherDto current) {

        return new WeatherRecord(
                current.getTime(),
                current.getInterval(),
                current.getTemperature2m(),
                current.getRelativeHumidity2m(),
                current.getApparentTemperature(),
                current.getPrecipitation(),
                current.getRain(),
                current.getSnowfall(),
                current.getWeatherCode(),
                current.getCloudCover(),
                current.getPressureMsl(),
                current.getWindSpeed10m(),
                current.getWindDirection10m(),
                current.getWindGusts10m());
    }

    private List<WeatherRecord> mapHourlyWeather(
            HourlyWeatherDto hourly) {

        List<String> times = hourly.getTime();

        if (times == null) {
            throw new IllegalStateException(
                    "Hourly time list cannot be null.");
        }

        int size = times.size();

        return IntStream.range(0, size)
                .mapToObj(i -> new WeatherRecord(
                        times.get(i),
                        null,
                        getValue(hourly.getTemperature2m(), i, "temperature2m"),
                        getValue(hourly.getRelativeHumidity2m(), i, "relativeHumidity2m"),
                        getValue(hourly.getApparentTemperature(), i, "apparentTemperature"),
                        getValue(hourly.getPrecipitation(), i, "precipitation"),
                        getValue(hourly.getRain(), i, "rain"),
                        getValue(hourly.getSnowfall(), i, "snowfall"),
                        getValue(hourly.getWeatherCode(), i, "weatherCode"),
                        getValue(hourly.getCloudCover(), i, "cloudCover"),
                        getValue(hourly.getPressureMsl(), i, "pressureMsl"),
                        getValue(hourly.getWindSpeed10m(), i, "windSpeed10m"),
                        getValue(hourly.getWindDirection10m(), i, "windDirection10m"),
                        getValue(hourly.getWindGusts10m(), i, "windGusts10m")))
                .toList();
    }

    private <T> T getValue(
            List<T> values,
            int index,
            String fieldName) {

        if (values == null || values.size() <= index) {
            throw new IllegalStateException(
                    "Missing hourly value: " + fieldName);
        }

        return values.get(index);
    }

    private void validateInput(
            Province province,
            OpenMeteoResponse response) {

        if (province == null || response == null) {
            throw new IllegalArgumentException(
                    "Province and API response cannot be null.");
        }

        if (response.getCurrent() == null
                || response.getHourly() == null
                || response.getTimezone() == null) {

            throw new IllegalStateException(
                    "Incomplete Open-Meteo response for "
                            + province.getName());
        }
    }
}