package com.example.weathercollector.client;

import com.example.weathercollector.dto.OpenMeteoResponse;
import com.example.weathercollector.province.Province;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OpenMeteoClientForecastTest {

        private static final Instant RUN = Instant.parse("2026-12-11T06:15:59Z");

        @Test
        void callsSingleRunsApiWithRunSpecificHourlyQueryFor81Provinces() {
                RestClient.Builder builder = RestClient.builder();
                MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
                OpenMeteoClient client = new OpenMeteoClient(builder, new SimpleMeterRegistry());
                List<Province> provinces = provinces(81);
                String expectedLatitudes = provinces.stream().map(p -> String.valueOf(p.getLatitude()))
                                .collect(Collectors.joining(","));
                String expectedLongitudes = provinces.stream().map(p -> String.valueOf(p.getLongitude()))
                                .collect(Collectors.joining(","));
                String body = "[" + String.join(",", java.util.Collections.nCopies(81, validHourlyResponse())) + "]";

                server.expect(request -> {
                        var uri = request.getURI();
                        var query = UriComponentsBuilder.fromUri(uri).build().getQueryParams();
                        assertThat(uri.getScheme() + "://" + uri.getAuthority())
                                        .isEqualTo("https://single-runs-api.open-meteo.com");
                        assertThat(uri.getPath()).isEqualTo("/v1/forecast");
                        assertThat(query.getFirst("latitude")).isEqualTo(expectedLatitudes);
                        assertThat(query.getFirst("longitude")).isEqualTo(expectedLongitudes);
                        assertThat(query.getFirst("models")).isEqualTo("dwd_icon_eu");
                        assertThat(query.getFirst("run")).isEqualTo("2026-12-11T06:15");
                        assertThat(query.getFirst("hourly")).isEqualTo("temperature_2m,relative_humidity_2m,"
                                        + "apparent_temperature,precipitation,rain,snowfall,weather_code,cloud_cover,pressure_msl,"
                                        + "wind_speed_10m,wind_direction_10m,wind_gusts_10m");
                        assertThat(query.getFirst("forecast_hours")).isEqualTo("24");
                        assertThat(query.getFirst("temperature_unit")).isEqualTo("celsius");
                        assertThat(query.getFirst("wind_speed_unit")).isEqualTo("kmh");
                        assertThat(query.getFirst("precipitation_unit")).isEqualTo("mm");
                        assertThat(query.getFirst("timezone")).isEqualTo("Europe/Istanbul");
                        assertThat(query.containsKey("current")).isFalse();
                }).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

                List<OpenMeteoResponse> responses = client.fetchForecastForRun(provinces, RUN);

                assertThat(responses).hasSize(81);
                assertThat(responses).allSatisfy(response -> assertThat(response.getHourly().getTime()).containsExactly(
                                "2026-12-11T09:00"));
                server.verify();
        }

        @Test
        void rejectsNullOrEmptyProvinceListAndNullRunWithoutHttpRequest() {
                RestClient.Builder builder = RestClient.builder();
                MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
                OpenMeteoClient client = new OpenMeteoClient(builder, new SimpleMeterRegistry());

                assertThatThrownBy(() -> client.fetchForecastForRun(null, RUN))
                                .isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> client.fetchForecastForRun(List.of(), RUN))
                                .isInstanceOf(IllegalArgumentException.class);
                assertThatThrownBy(() -> client.fetchForecastForRun(provinces(1), null))
                                .isInstanceOf(IllegalArgumentException.class);
                server.verify();
        }

        @Test
        void rejectsResponseCountMismatch() {
                RestClient.Builder builder = RestClient.builder();
                MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
                OpenMeteoClient client = new OpenMeteoClient(builder, new SimpleMeterRegistry());
                server.expect(request -> {
                }).andRespond(withSuccess(
                                "[" + validHourlyResponse() + "]", MediaType.APPLICATION_JSON));

                assertThatThrownBy(() -> client.fetchForecastForRun(provinces(2), RUN))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("response count");
                server.verify();
        }

        @Test
        void rejectsMissingHourlyData() {
                RestClient.Builder builder = RestClient.builder();
                MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
                OpenMeteoClient client = new OpenMeteoClient(builder, new SimpleMeterRegistry());
                server.expect(request -> {
                }).andRespond(withSuccess("[{}]", MediaType.APPLICATION_JSON));

                assertThatThrownBy(() -> client.fetchForecastForRun(provinces(1), RUN))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("Hourly forecast data is missing");
                server.verify();
        }

        @Test
        void rejectsHourlyVariablesWhoseArrayDoesNotMatchTimeArray() {
                RestClient.Builder builder = RestClient.builder();
                MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
                OpenMeteoClient client = new OpenMeteoClient(builder, new SimpleMeterRegistry());
                String invalidHourly = validHourlyResponse().replace("\"temperature_2m\":[17.0]",
                                "\"temperature_2m\":[]");
                server.expect(request -> {
                }).andRespond(withSuccess("[" + invalidHourly + "]", MediaType.APPLICATION_JSON));

                assertThatThrownBy(() -> client.fetchForecastForRun(provinces(1), RUN))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("temperature_2m data is incomplete");
                server.verify();
        }

        private String validHourlyResponse() {
                return "{\"hourly\":{" +
                                "\"time\":[\"2026-12-11T09:00\"]," +
                                "\"temperature_2m\":[17.0]," +
                                "\"relative_humidity_2m\":[60.0]," +
                                "\"apparent_temperature\":[16.0]," +
                                "\"precipitation\":[0.0],\"rain\":[0.0],\"snowfall\":[0.0]," +
                                "\"weather_code\":[2],\"cloud_cover\":[20.0],\"pressure_msl\":[1010.0]," +
                                "\"wind_speed_10m\":[5.0],\"wind_direction_10m\":[180.0]," +
                                "\"wind_gusts_10m\":[8.0]}}";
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
