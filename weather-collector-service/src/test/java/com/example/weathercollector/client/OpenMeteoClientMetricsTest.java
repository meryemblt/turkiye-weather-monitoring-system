
package com.example.weathercollector.client;

import com.example.weathercollector.province.Province;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OpenMeteoClientMetricsTest {

    private SimpleMeterRegistry registry;
    private MockRestServiceServer server;
    private OpenMeteoClient client;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new OpenMeteoClient(builder, registry);
    }

    @AfterEach
    void tearDown() {
        registry.close();
    }

    @Test
    void recordsSuccessfulCurrentWeatherRequest() {
        server.expect(request -> assertThat(request.getURI().getHost())
                .isEqualTo("api.open-meteo.com"))
                .andRespond(withSuccess(
                        """
                                [{"current":{"time":"2026-12-18T09:00"}}]
                                """,
                        MediaType.APPLICATION_JSON));

        client.fetchCurrentWeather(provinces());

        assertRequestCount("current_weather", "success", 1);
        assertTimerCount("current_weather", 1);
        server.verify();
    }

    @Test
    void recordsSuccessfulForecastRequest() {
        server.expect(request -> assertThat(request.getURI().getHost())
                .isEqualTo("single-runs-api.open-meteo.com"))
                .andRespond(withSuccess(forecastResponse(), MediaType.APPLICATION_JSON));

        client.fetchForecastForRun(
                provinces(),
                java.time.Instant.parse("2026-12-18T06:00:00Z"));

        assertRequestCount("forecast", "success", 1);
        assertTimerCount("forecast", 1);
        server.verify();
    }

    @Test
    void recordsSuccessfulMetadataRequest() {
        server.expect(request -> assertThat(request.getURI().getPath())
                .contains("meta.json"))
                .andRespond(withSuccess(
                        """
                                {
                                  "last_run_initialisation_time": 1797573600,
                                  "last_run_availability_time": 1797575400,
                                  "update_interval_seconds": 10800
                                }
                                """,
                        MediaType.APPLICATION_JSON));

        client.fetchIconEuMetadata();

        assertRequestCount("metadata", "success", 1);
        assertTimerCount("metadata", 1);
        server.verify();
    }

    @Test
    void recordsHttpFailureAndStatusCode() {
        server.expect(request -> {
        })
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(client::fetchIconEuMetadata)
                .isInstanceOf(RestClientResponseException.class);

        assertRequestCount("metadata", "failure", 1);

        assertThat(registry.get("openmeteo.api.request.failures")
                .tags("operation", "metadata", "category", "http", "status", "503")
                .counter().count()).isEqualTo(1);

        assertTimerCount("metadata", 1);
        server.verify();
    }

    @Test
    void recordsInvalidResponseFailure() {
        server.expect(request -> {
        })
                .andRespond(withSuccess("[{}]", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.fetchCurrentWeather(provinces()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Current weather data is missing");

        assertRequestCount("current_weather", "failure", 1);

        assertThat(registry.get("openmeteo.api.request.failures")
                .tags("operation", "current_weather",
                        "category", "invalid_response", "status", "none")
                .counter().count()).isEqualTo(1);

        assertTimerCount("current_weather", 1);
        server.verify();
    }

    private List<Province> provinces() {
        Province province = new Province();
        province.setPlateCode(1);
        province.setName("Test Province");
        province.setLatitude(39.9);
        province.setLongitude(32.8);
        return List.of(province);
    }

    private String forecastResponse() {
        return """
                [{
                  "hourly": {
                    "time": ["2026-12-18T09:00"],
                    "temperature_2m": [17.0],
                    "relative_humidity_2m": [60.0],
                    "apparent_temperature": [16.0],
                    "precipitation": [0.0],
                    "rain": [0.0],
                    "snowfall": [0.0],
                    "weather_code": [2],
                    "cloud_cover": [20.0],
                    "pressure_msl": [1010.0],
                    "wind_speed_10m": [5.0],
                    "wind_direction_10m": [180.0],
                    "wind_gusts_10m": [8.0]
                  }
                }]
                """;
    }

    private void assertRequestCount(String operation, String outcome, double expected) {
        assertThat(registry.get("openmeteo.api.requests")
                .tags("operation", operation, "outcome", outcome)
                .counter().count()).isEqualTo(expected);
    }

    private void assertTimerCount(String operation, long expected) {
        assertThat(registry.get("openmeteo.api.request.duration")
                .tag("operation", operation)
                .timer().count()).isEqualTo(expected);
    }
}
