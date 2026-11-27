
package com.example.weathercollector;

import com.example.weathercollector.client.OpenMeteoClient;
import com.example.weathercollector.dto.CurrentWeatherDto;
import com.example.weathercollector.dto.HourlyWeatherDto;
import com.example.weathercollector.dto.OpenMeteoResponse;
import com.example.weathercollector.province.Province;
import com.example.weathercollector.province.ProvinceLoader;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.List;

import com.example.weathercollector.messaging.dto.WeatherObservationEvent;
import com.example.weathercollector.messaging.mapper.WeatherEventMapper;
import com.example.weathercollector.messaging.publisher.WeatherEventPublisher;

@Component
public class OpenMeteoApiTestRunner implements CommandLineRunner {

        private final ProvinceLoader provinceLoader;
        private final OpenMeteoClient openMeteoClient;

        private final WeatherEventMapper weatherEventMapper;
        private final WeatherEventPublisher weatherEventPublisher;

        public OpenMeteoApiTestRunner(
                        ProvinceLoader provinceLoader,
                        OpenMeteoClient openMeteoClient,
                        WeatherEventMapper weatherEventMapper,
                        WeatherEventPublisher weatherEventPublisher) {

                this.provinceLoader = provinceLoader;
                this.openMeteoClient = openMeteoClient;
                this.weatherEventMapper = weatherEventMapper;
                this.weatherEventPublisher = weatherEventPublisher;
        }

        @Override
        public void run(String... args) {

                List<Province> provinces = provinceLoader.loadProvinces();

                System.out.println(
                                "Total provinces: " + provinces.size());

                List<OpenMeteoResponse> responses = openMeteoClient.fetchWeather(provinces);

                System.out.println(
                                "\n===== OPEN-METEO RESULTS =====");

                int publishedCount = 0;

                for (int i = 0; i < provinces.size(); i++) {

                        Province province = provinces.get(i);

                        OpenMeteoResponse response = responses.get(i);

                        // 1. Validate API response
                        validateResponse(province, response);

                        // 2. Convert API response into event DTO
                        WeatherObservationEvent event = weatherEventMapper.toEvent(
                                        province,
                                        response);

                        // 3. Publish event to RabbitMQ
                        weatherEventPublisher.publish(event);

                        publishedCount++;

                        // 4. Print weather information
                        printWeather(province, response);
                }

                System.out.println(
                                "\n===== PUBLISHING SUMMARY =====");

                System.out.println(
                                "Successfully published: "
                                                + publishedCount
                                                + " weather events.");
        }

        private void validateResponse(
                        Province province,
                        OpenMeteoResponse response) {

                if (response == null) {
                        throw new IllegalStateException(
                                        "Null API response for " + province.getName());
                }

                CurrentWeatherDto current = response.getCurrent();
                HourlyWeatherDto hourly = response.getHourly();

                if (current == null) {
                        throw new IllegalStateException(
                                        "Current weather is missing for " +
                                                        province.getName());
                }

                if (hourly == null || hourly.getTime() == null) {
                        throw new IllegalStateException(
                                        "Hourly weather is missing for " +
                                                        province.getName());
                }

                int expectedSize = hourly.getTime().size();

                validateList("temperature_2m",
                                hourly.getTemperature2m(), expectedSize, province);

                validateList("relative_humidity_2m",
                                hourly.getRelativeHumidity2m(), expectedSize, province);

                validateList("apparent_temperature",
                                hourly.getApparentTemperature(), expectedSize, province);

                validateList("precipitation",
                                hourly.getPrecipitation(), expectedSize, province);

                validateList("rain",
                                hourly.getRain(), expectedSize, province);

                validateList("snowfall",
                                hourly.getSnowfall(), expectedSize, province);

                validateList("weather_code",
                                hourly.getWeatherCode(), expectedSize, province);

                validateList("cloud_cover",
                                hourly.getCloudCover(), expectedSize, province);

                validateList("pressure_msl",
                                hourly.getPressureMsl(), expectedSize, province);

                validateList("wind_speed_10m",
                                hourly.getWindSpeed10m(), expectedSize, province);

                validateList("wind_direction_10m",
                                hourly.getWindDirection10m(), expectedSize, province);

                validateList("wind_gusts_10m",
                                hourly.getWindGusts10m(), expectedSize, province);
        }

        private void validateList(
                        String fieldName,
                        List<?> values,
                        int expectedSize,
                        Province province) {

                if (values == null) {
                        throw new IllegalStateException(
                                        fieldName + " is missing for " +
                                                        province.getName());
                }

                if (values.size() != expectedSize) {
                        throw new IllegalStateException(
                                        fieldName + " has an unexpected length for " +
                                                        province.getName() +
                                                        ". Expected: " + expectedSize +
                                                        ", Received: " + values.size());
                }
        }

        private void printWeather(
                        Province province,
                        OpenMeteoResponse response) {

                CurrentWeatherDto current = response.getCurrent();
                HourlyWeatherDto hourly = response.getHourly();

                System.out.println(
                                "\n========================================");

                System.out.println(
                                "Province: " + province.getName());

                System.out.println(
                                "Requested coordinates: " +
                                                province.getLatitude() + ", " +
                                                province.getLongitude());

                System.out.println(
                                "Response grid coordinates: " +
                                                response.getLatitude() + ", " +
                                                response.getLongitude());

                System.out.println(
                                "Timezone: " + response.getTimezone());

                System.out.println("\n--- CURRENT WEATHER ---");

                System.out.println("Time: " + current.getTime());

                System.out.println(
                                "Temperature: " +
                                                current.getTemperature2m() + " °C");

                System.out.println(
                                "Humidity: " +
                                                current.getRelativeHumidity2m() + " %");

                System.out.println(
                                "Apparent temperature: " +
                                                current.getApparentTemperature() + " °C");

                System.out.println(
                                "Precipitation: " +
                                                current.getPrecipitation() + " mm");

                System.out.println(
                                "Rain: " + current.getRain() + " mm");

                System.out.println(
                                "Snowfall: " + current.getSnowfall() + " cm");

                System.out.println(
                                "Weather code: " + current.getWeatherCode());

                System.out.println(
                                "Cloud cover: " + current.getCloudCover() + " %");

                System.out.println(
                                "Pressure: " + current.getPressureMsl() + " hPa");

                System.out.println(
                                "Wind speed: " + current.getWindSpeed10m() + " km/h");

                System.out.println(
                                "Wind direction: " +
                                                current.getWindDirection10m() + "°");

                System.out.println(
                                "Wind gusts: " + current.getWindGusts10m() + " km/h");

                System.out.println("\n--- HOURLY FORECAST ---");

                System.out.println(
                                "Hourly forecast count: " + hourly.getTime().size());

                int first = 0;

                System.out.println(
                                "First forecast time: " + hourly.getTime().get(first));

                System.out.println(
                                "Temperature: " +
                                                hourly.getTemperature2m().get(first));

                System.out.println(
                                "Humidity: " +
                                                hourly.getRelativeHumidity2m().get(first));

                System.out.println(
                                "Apparent temperature: " +
                                                hourly.getApparentTemperature().get(first));

                System.out.println(
                                "Precipitation: " +
                                                hourly.getPrecipitation().get(first));

                System.out.println(
                                "Weather code: " +
                                                hourly.getWeatherCode().get(first));

                System.out.println(
                                "Cloud cover: " +
                                                hourly.getCloudCover().get(first));

                System.out.println(
                                "Pressure: " +
                                                hourly.getPressureMsl().get(first));

                System.out.println(
                                "Wind speed: " +
                                                hourly.getWindSpeed10m().get(first));

                System.out.println(
                                "Wind direction: " +
                                                hourly.getWindDirection10m().get(first));

                System.out.println(
                                "Wind gusts: " +
                                                hourly.getWindGusts10m().get(first));

                System.out.println(
                                "All hourly arrays have " +
                                                hourly.getTime().size() + " elements.");
        }
}
