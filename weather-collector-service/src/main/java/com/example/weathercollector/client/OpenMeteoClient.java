
package com.example.weathercollector.client;

import com.example.weathercollector.dto.OpenMeteoResponse;
import com.example.weathercollector.province.Province;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.stream.Collectors;

import com.example.weathercollector.dto.IconEuMetadataDto;

@Component
public class OpenMeteoClient {

        private static final String BASE_URL = "https://api.open-meteo.com";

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

        private final RestClient restClient;

        private static final String ICON_EU_METADATA_PATH = "/data/dwd_icon_eu_native/static/meta.json";

        public OpenMeteoClient(RestClient.Builder restClientBuilder) {
                this.restClient = restClientBuilder
                                .baseUrl(BASE_URL)
                                .build();
        }

        public List<OpenMeteoResponse> fetchWeather(
                        List<Province> provinces) {

                if (provinces == null || provinces.isEmpty()) {
                        throw new IllegalArgumentException(
                                        "Province list cannot be empty.");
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

                if (responses == null ||
                                responses.size() != provinces.size()) {
                        throw new IllegalStateException(
                                        "API response count does not match request count. " +
                                                        "Requested: " + provinces.size() +
                                                        ", Received: " +
                                                        (responses == null ? 0 : responses.size()));
                }

                return responses;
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
