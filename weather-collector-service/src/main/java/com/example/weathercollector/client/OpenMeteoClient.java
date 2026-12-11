package com.example.weathercollector.client;

import com.example.weathercollector.dto.OpenMeteoResponse;
import com.example.weathercollector.dto.HourlyWeatherDto;
import com.example.weathercollector.province.Province;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.stream.Collectors;

import com.example.weathercollector.dto.IconEuMetadataDto;

@Component
public class OpenMeteoClient {

        private static final String BASE_URL = "https://api.open-meteo.com";

        private static final String SINGLE_RUNS_BASE_URL = "https://single-runs-api.open-meteo.com";

        private static final String WEATHER_VARIABLES = "temperature_2m," +
                        "relative_humidity_2m," +
                        "apparent_temperature," +
                        "precipitation," +
                        "rain," +
                        "snowfall," +
                        "weather_code," +
                        "cloud_cover," +
                        "pressure_msl," +
                        "wind_speed_10m," +
                        "wind_direction_10m," +
                        "wind_gusts_10m";

        private static final String CURRENT_WEATHER_VARIABLES = WEATHER_VARIABLES;

        private static final DateTimeFormatter RUN_FORMATTER =
                        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm").withZone(ZoneOffset.UTC);

        private final RestClient restClient;
        private final RestClient singleRunsRestClient;

        private static final String ICON_EU_METADATA_PATH = "/data/dwd_icon_eu_native/static/meta.json";

        public OpenMeteoClient(RestClient.Builder restClientBuilder) {
                this.restClient = restClientBuilder
                                .baseUrl(BASE_URL)
                                .build();
                this.singleRunsRestClient = restClientBuilder
                                .baseUrl(SINGLE_RUNS_BASE_URL)
                                .build();
        }

        public List<OpenMeteoResponse> fetchWeather(
                        List<Province> provinces) {

                if (provinces == null || provinces.isEmpty()) {
                        throw new IllegalArgumentException("Province list cannot be empty.");
                }

                String latitudes = provinces.stream()
                                .map(p -> String.valueOf(p.getLatitude()))
                                .collect(Collectors.joining(","));

                String longitudes = provinces.stream()
                                .map(p -> String.valueOf(p.getLongitude()))
                                .collect(Collectors.joining(","));

                List<OpenMeteoResponse> responses = restClient.get()

                                .uri(uriBuilder -> uriBuilder
                                                .path("/v1/forecast")

                                                .queryParam("latitude", latitudes)
                                                .queryParam("longitude", longitudes)

                                                .queryParam("current", WEATHER_VARIABLES)
                                                .queryParam("hourly", WEATHER_VARIABLES)

                                                .queryParam("temperature_unit", "celsius")
                                                .queryParam("wind_speed_unit", "kmh")
                                                .queryParam("precipitation_unit", "mm")

                                                .queryParam("timezone", "Europe/Istanbul")
                                                .queryParam("forecast_hours", 24)

                                                .build())

                                .retrieve()
                                .body(new ParameterizedTypeReference<List<OpenMeteoResponse>>() {
                                });

                if (responses == null || responses.size() != provinces.size()) {
                        throw new IllegalStateException("API response count does not match request count. " +
                                        "Requested: " + provinces.size() +
                                        ", Received: " +
                                        (responses == null ? 0 : responses.size()));
                }
                return responses;
        }

        public List<OpenMeteoResponse> fetchCurrentWeather(List<Province> provinces) {
                if (provinces == null || provinces.isEmpty()) {
                        throw new IllegalArgumentException("Province list cannot be empty.");
                }

                String latitudes = provinces.stream()
                                .map(p -> String.valueOf(p.getLatitude()))
                                .collect(Collectors.joining(","));

                String longitudes = provinces.stream()
                                .map(p -> String.valueOf(p.getLongitude()))
                                .collect(Collectors.joining(","));

                List<OpenMeteoResponse> responses = restClient.get()
                                .uri(uriBuilder -> uriBuilder
                                                .path("/v1/forecast")
                                                .queryParam("latitude", latitudes)
                                                .queryParam("longitude", longitudes)
                                                .queryParam("models", "dwd_icon_eu")
                                                .queryParam("current", CURRENT_WEATHER_VARIABLES)
                                                .queryParam("temperature_unit", "celsius")
                                                .queryParam("wind_speed_unit", "kmh")
                                                .queryParam("precipitation_unit", "mm")
                                                .queryParam("timezone", "Europe/Istanbul")
                                                .build())
                                .retrieve()
                                .body(new ParameterizedTypeReference<List<OpenMeteoResponse>>() {
                                });

                if (responses == null || responses.size() != provinces.size()) {
                        throw new IllegalStateException("API response count does not match request count. "
                                        + "Requested: " + provinces.size() + ", Received: "
                                        + (responses == null ? 0 : responses.size()));
                }

                for (int i = 0; i < responses.size(); i++) {
                        OpenMeteoResponse response = responses.get(i);
                        if (response == null || response.getCurrent() == null
                                        || response.getCurrent().getTime() == null) {
                                throw new IllegalStateException("Current weather data is missing for "
                                                + provinces.get(i).getName());
                        }
                }
                return responses;
        }

        public List<OpenMeteoResponse> fetchForecastForRun(
                        List<Province> provinces,
                        Instant runInitialisationTime) {
                if (provinces == null || provinces.isEmpty()) {
                        throw new IllegalArgumentException("Province list cannot be empty.");
                }
                if (runInitialisationTime == null) {
                        throw new IllegalArgumentException("Run initialisation time cannot be null.");
                }

                String latitudes = provinces.stream()
                                .map(p -> String.valueOf(p.getLatitude()))
                                .collect(Collectors.joining(","));
                String longitudes = provinces.stream()
                                .map(p -> String.valueOf(p.getLongitude()))
                                .collect(Collectors.joining(","));
                String run = RUN_FORMATTER.format(runInitialisationTime);

                List<OpenMeteoResponse> responses = singleRunsRestClient.get()
                                .uri(uriBuilder -> uriBuilder
                                                .path("/v1/forecast")
                                                .queryParam("latitude", latitudes)
                                                .queryParam("longitude", longitudes)
                                                .queryParam("models", "dwd_icon_eu")
                                                .queryParam("run", run)
                                                .queryParam("hourly", WEATHER_VARIABLES)
                                                .queryParam("forecast_hours", 24)
                                                .queryParam("temperature_unit", "celsius")
                                                .queryParam("wind_speed_unit", "kmh")
                                                .queryParam("precipitation_unit", "mm")
                                                .queryParam("timezone", "Europe/Istanbul")
                                                .build())
                                .retrieve()
                                .body(new ParameterizedTypeReference<List<OpenMeteoResponse>>() {
                                });

                if (responses == null || responses.size() != provinces.size()) {
                        throw new IllegalStateException("API response count does not match request count. "
                                        + "Requested: " + provinces.size() + ", Received: "
                                        + (responses == null ? 0 : responses.size()));
                }

                for (int i = 0; i < responses.size(); i++) {
                        validateHourlyResponse(responses.get(i), provinces.get(i));
                }
                return responses;
        }

        private void validateHourlyResponse(OpenMeteoResponse response, Province province) {
                if (response == null || response.getHourly() == null || response.getHourly().getTime() == null
                                || response.getHourly().getTime().isEmpty()) {
                        throw new IllegalStateException("Hourly forecast data is missing for " + province.getName());
                }

                HourlyWeatherDto hourly = response.getHourly();
                int expectedSize = hourly.getTime().size();
                validateHourlySize(hourly.getTemperature2m(), expectedSize, "temperature_2m", province);
                validateHourlySize(hourly.getRelativeHumidity2m(), expectedSize, "relative_humidity_2m", province);
                validateHourlySize(hourly.getApparentTemperature(), expectedSize, "apparent_temperature", province);
                validateHourlySize(hourly.getPrecipitation(), expectedSize, "precipitation", province);
                validateHourlySize(hourly.getRain(), expectedSize, "rain", province);
                validateHourlySize(hourly.getSnowfall(), expectedSize, "snowfall", province);
                validateHourlySize(hourly.getWeatherCode(), expectedSize, "weather_code", province);
                validateHourlySize(hourly.getCloudCover(), expectedSize, "cloud_cover", province);
                validateHourlySize(hourly.getPressureMsl(), expectedSize, "pressure_msl", province);
                validateHourlySize(hourly.getWindSpeed10m(), expectedSize, "wind_speed_10m", province);
                validateHourlySize(hourly.getWindDirection10m(), expectedSize, "wind_direction_10m", province);
                validateHourlySize(hourly.getWindGusts10m(), expectedSize, "wind_gusts_10m", province);
        }

        private void validateHourlySize(List<?> values, int expectedSize, String variable, Province province) {
                if (values == null || values.size() != expectedSize) {
                        throw new IllegalStateException("Hourly " + variable + " data is incomplete for "
                                        + province.getName());
                }
        }

        public IconEuMetadataDto fetchIconEuMetadata() {

                IconEuMetadataDto metadata = restClient.get()
                                .uri(ICON_EU_METADATA_PATH)
                                .retrieve()
                                .body(IconEuMetadataDto.class);

                if (metadata == null) {
                        throw new IllegalStateException("ICON-EU metadata response is empty.");
                }
                return metadata;
        }
}
