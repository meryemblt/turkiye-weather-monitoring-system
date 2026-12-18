package com.example.weathercollector.client;

import com.example.weathercollector.dto.OpenMeteoResponse;
import com.example.weathercollector.province.Province;
import com.example.weathercollector.province.ProvinceLoader;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

/**
 * Uses the real 81-province dataset with deterministic mock Open-Meteo
 * responses.
 * No request is sent to the public Open-Meteo API. Values are illustrative test
 * data.
 */
class AllProvincesMockApiTest {

    private static final Instant RUN = Instant.parse("2026-12-16T00:00:00Z");
    private static final String WEATHER_TIME = "2026-12-16T09:00";
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    @Test
    void fetchesAndPrintsCurrentWeatherJsonForAllProvincesWithoutExternalHttp() throws Exception {
        List<Province> provinces = loadProvinces();
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        OpenMeteoClient client = new OpenMeteoClient(builder, new SimpleMeterRegistry());
        String expectedLatitudes = coordinates(provinces, true);
        String expectedLongitudes = coordinates(provinces, false);
        String responseBody = responseArray(provinces, false);

        server.expect(request -> {
            var uri = request.getURI();
            var query = UriComponentsBuilder.fromUri(uri).build().getQueryParams();
            assertThat(uri.getHost()).isEqualTo("api.open-meteo.com");
            assertThat(uri.getPath()).isEqualTo("/v1/forecast");
            assertThat(query.getFirst("latitude")).isEqualTo(expectedLatitudes);
            assertThat(query.getFirst("longitude")).isEqualTo(expectedLongitudes);
            assertThat(query.getFirst("models")).isEqualTo("dwd_icon_eu");
            assertThat(query.getFirst("current")).isNotBlank();
        }).andRespond(withSuccess(responseBody, MediaType.APPLICATION_JSON));

        List<OpenMeteoResponse> responses = client.fetchCurrentWeather(provinces);

        assertThat(responses).hasSize(81);
        assertThat(responses)
                .allSatisfy(response -> assertThat(response.getCurrent().getTime()).isEqualTo(WEATHER_TIME));
        printJsonResponses("CURRENT WEATHER - MOCK JSON", provinces, responses);
        server.verify();
    }

    @Test
    void fetchesAndPrintsForecastJsonForAllProvincesWithoutExternalHttp() throws Exception {
        List<Province> provinces = loadProvinces();
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        OpenMeteoClient client = new OpenMeteoClient(builder, new SimpleMeterRegistry());
        String expectedLatitudes = coordinates(provinces, true);
        String expectedLongitudes = coordinates(provinces, false);
        String responseBody = responseArray(provinces, true);

        server.expect(request -> {
            var uri = request.getURI();
            var query = UriComponentsBuilder.fromUri(uri).build().getQueryParams();
            assertThat(uri.getHost()).isEqualTo("single-runs-api.open-meteo.com");
            assertThat(uri.getPath()).isEqualTo("/v1/forecast");
            assertThat(query.getFirst("latitude")).isEqualTo(expectedLatitudes);
            assertThat(query.getFirst("longitude")).isEqualTo(expectedLongitudes);
            assertThat(query.getFirst("models")).isEqualTo("dwd_icon_eu");
            assertThat(query.getFirst("run")).isEqualTo("2026-12-16T00:00");
            assertThat(query.getFirst("hourly")).isNotBlank();
        }).andRespond(withSuccess(responseBody, MediaType.APPLICATION_JSON));

        List<OpenMeteoResponse> responses = client.fetchForecastForRun(provinces, RUN);

        assertThat(responses).hasSize(81);
        assertThat(responses)
                .allSatisfy(response -> assertThat(response.getHourly().getTime()).containsExactly(WEATHER_TIME));
        printJsonResponses("ICON-EU FORECAST - MOCK JSON", provinces, responses);
        server.verify();
    }

    private List<Province> loadProvinces() {
        List<Province> provinces = new ProvinceLoader(JsonMapper.builder().build()).loadProvinces();
        assertThat(provinces).hasSize(81);
        assertThat(provinces).extracting(Province::getPlateCode)
                .containsExactlyElementsOf(IntStream.rangeClosed(1, 81).boxed().toList());
        return provinces;
    }

    private String coordinates(List<Province> provinces, boolean latitude) {
        return provinces.stream()
                .map(province -> String.valueOf(latitude ? province.getLatitude() : province.getLongitude()))
                .collect(Collectors.joining(","));
    }

    private String responseArray(List<Province> provinces, boolean forecast) {
        return "[" + provinces.stream()
                .map(province -> forecast ? hourlyResponse(province) : currentResponse(province))
                .collect(Collectors.joining(",")) + "]";
    }

    private String currentResponse(Province province) {
        int plate = province.getPlateCode();
        double temperature = 8.0 + plate % 23;
        double humidity = 35.0 + plate % 61;
        double windSpeed = 3.0 + plate % 14;
        return String.format(Locale.ROOT,
                "{\"latitude\":%s,\"longitude\":%s,\"elevation\":%d," +
                        "\"generationtime_ms\":1.2,\"utc_offset_seconds\":10800," +
                        "\"timezone\":\"Europe/Istanbul\",\"timezone_abbreviation\":\"GMT+3\"," +
                        "\"current\":{\"time\":\"%s\",\"interval\":900," +
                        "\"temperature_2m\":%.1f,\"relative_humidity_2m\":%.1f," +
                        "\"apparent_temperature\":%.1f,\"precipitation\":0.0,\"rain\":0.0," +
                        "\"snowfall\":0.0,\"weather_code\":%d,\"cloud_cover\":%d," +
                        "\"pressure_msl\":%.1f,\"wind_speed_10m\":%.1f," +
                        "\"wind_direction_10m\":%d,\"wind_gusts_10m\":%.1f}," +
                        "\"current_units\":{\"temperature_2m\":\"°C\",\"relative_humidity_2m\":\"%%\"}}",
                province.getLatitude(), province.getLongitude(), 100 + plate, WEATHER_TIME,
                temperature, humidity, temperature - 1.0, plate % 4, (plate * 7) % 100,
                1000.0 + plate % 25, windSpeed, (plate * 13) % 360, windSpeed + 4.0);
    }

    private String hourlyResponse(Province province) {
        int plate = province.getPlateCode();
        double temperature = 7.0 + plate % 24;
        double humidity = 40.0 + plate % 56;
        double windSpeed = 2.0 + plate % 15;
        return String.format(Locale.ROOT,
                "{\"latitude\":%s,\"longitude\":%s,\"elevation\":%d," +
                        "\"generationtime_ms\":1.2,\"utc_offset_seconds\":10800," +
                        "\"timezone\":\"Europe/Istanbul\",\"timezone_abbreviation\":\"GMT+3\"," +
                        "\"hourly\":{\"time\":[\"%s\"],\"temperature_2m\":[%.1f]," +
                        "\"relative_humidity_2m\":[%.1f],\"apparent_temperature\":[%.1f]," +
                        "\"precipitation\":[0.0],\"rain\":[0.0],\"snowfall\":[0.0]," +
                        "\"weather_code\":[%d],\"cloud_cover\":[%d],\"pressure_msl\":[%.1f]," +
                        "\"wind_speed_10m\":[%.1f],\"wind_direction_10m\":[%d]," +
                        "\"wind_gusts_10m\":[%.1f]}," +
                        "\"hourly_units\":{\"temperature_2m\":\"°C\"}}",
                province.getLatitude(), province.getLongitude(), 100 + plate, WEATHER_TIME,
                temperature, humidity, temperature - 1.0, plate % 4, (plate * 7) % 100,
                1000.0 + plate % 25, windSpeed, (plate * 13) % 360, windSpeed + 4.0);
    }

    private void printJsonResponses(String title, List<Province> provinces,
            List<OpenMeteoResponse> responses) throws Exception {
        System.out.println("\n========== " + title + " (81 PROVINCES) ==========");
        System.out.println("WARNING: These are generated mock values, not live Open-Meteo data.");
        for (int i = 0; i < responses.size(); i++) {
            Province province = provinces.get(i);
            System.out.printf("\n[%02d] %s | latitude=%s | longitude=%s%n",
                    province.getPlateCode(), province.getName(),
                    province.getLatitude(), province.getLongitude());
            System.out.println(JSON_MAPPER.writeValueAsString(responses.get(i)));
        }
        System.out.println("========== END " + title + " ==========\n");
    }
}
