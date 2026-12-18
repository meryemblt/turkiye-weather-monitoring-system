package com.example.weathercollector.client;

import com.example.weathercollector.dto.OpenMeteoResponse;
import com.example.weathercollector.province.Province;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OpenMeteoClientCurrentWeatherTest {

        @Test
        void sendsAllProvinceCoordinatesAndCurrentOnlyIconEuQuery() {
                RestClient.Builder builder = RestClient.builder();
                MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
                OpenMeteoClient client = new OpenMeteoClient(builder, new SimpleMeterRegistry());
                List<Province> provinces = provinces(81);
                String expectedLatitudes = provinces.stream().map(p -> String.valueOf(p.getLatitude()))
                                .collect(java.util.stream.Collectors.joining(","));
                String expectedLongitudes = provinces.stream().map(p -> String.valueOf(p.getLongitude()))
                                .collect(java.util.stream.Collectors.joining(","));
                String body = "[" + String.join(",", java.util.Collections.nCopies(81,
                                "{\"current\":{\"time\":\"2026-12-11T09:00\"}}")) + "]";

                server.expect(request -> {
                        var query = UriComponentsBuilder.fromUri(request.getURI()).build().getQueryParams();
                        assertThat(request.getURI().getPath()).isEqualTo("/v1/forecast");
                        assertThat(query.getFirst("latitude")).isEqualTo(expectedLatitudes);
                        assertThat(query.getFirst("longitude")).isEqualTo(expectedLongitudes);
                        assertThat(query.getFirst("models")).isEqualTo("dwd_icon_eu");
                        assertThat(query.getFirst("current")).isEqualTo("temperature_2m,relative_humidity_2m,"
                                        + "apparent_temperature,precipitation,rain,snowfall,weather_code,cloud_cover,pressure_msl,"
                                        + "wind_speed_10m,wind_direction_10m,wind_gusts_10m");
                        assertThat(query.getFirst("temperature_unit")).isEqualTo("celsius");
                        assertThat(query.getFirst("wind_speed_unit")).isEqualTo("kmh");
                        assertThat(query.getFirst("precipitation_unit")).isEqualTo("mm");
                        assertThat(query.getFirst("timezone")).isEqualTo("Europe/Istanbul");
                        assertThat(query.containsKey("hourly")).isFalse();
                        assertThat(query.containsKey("forecast_hours")).isFalse();
                }).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

                List<OpenMeteoResponse> responses = client.fetchCurrentWeather(provinces);

                assertThat(responses).hasSize(81);
                assertThat(responses).allSatisfy(response -> assertThat(response.getCurrent()).isNotNull());
                server.verify();
        }

        @Test
        void rejectsNullAndEmptyProvinceLists() {
                OpenMeteoClient client = new OpenMeteoClient(RestClient.builder(), new SimpleMeterRegistry());

                assertThatThrownBy(() -> client.fetchCurrentWeather(null))
                                .isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> client.fetchCurrentWeather(List.of()))
                                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void rejectsResponseCountMismatch() {
                RestClient.Builder builder = RestClient.builder();
                MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
                OpenMeteoClient client = new OpenMeteoClient(builder, new SimpleMeterRegistry());
                server.expect(request -> {
                }).andRespond(withSuccess(
                                "[{\"current\":{\"time\":\"2026-12-11T09:00\"}}]", MediaType.APPLICATION_JSON));

                assertThatThrownBy(() -> client.fetchCurrentWeather(provinces(2)))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("response count");
                server.verify();
        }

        @Test
        void rejectsResponseWithoutCurrentData() {
                RestClient.Builder builder = RestClient.builder();
                MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
                OpenMeteoClient client = new OpenMeteoClient(builder, new SimpleMeterRegistry());
                server.expect(request -> {
                }).andRespond(withSuccess("[{}]", MediaType.APPLICATION_JSON));

                assertThatThrownBy(() -> client.fetchCurrentWeather(provinces(1)))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("Current weather data is missing");
                server.verify();
        }

        private List<Province> provinces(int count) {
                List<Province> provinces = new ArrayList<>();
                for (int i = 0; i < count; i++) {
                        Province province = new Province();
                        province.setPlateCode(i + 1);
                        province.setName("Province " + (i + 1));
                        province.setLatitude(10.25 + i);
                        province.setLongitude(20.5 + i);
                        provinces.add(province);
                }
                return provinces;
        }
}
