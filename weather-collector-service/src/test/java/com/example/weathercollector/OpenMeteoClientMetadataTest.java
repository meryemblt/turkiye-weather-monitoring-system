
package com.example.weathercollector;

import com.example.weathercollector.client.OpenMeteoClient;
import com.example.weathercollector.dto.IconEuMetadataDto;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OpenMeteoClientMetadataTest {

        @Test
        void shouldFetchIconEuMetadataWithoutExternalHttp() {
                RestClient.Builder builder = RestClient.builder();
                MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

                OpenMeteoClient client = new OpenMeteoClient(builder, new SimpleMeterRegistry());

                String responseBody = """
                                {
                                    "last_run_initialisation_time": 1797573600,
                                    "last_run_modification_time": 1797577200,
                                    "last_run_availability_time": 1797575400,
                                    "temporal_resolution_seconds": 3600,
                                    "update_interval_seconds": 10800,
                                    "data_end_time": 1797660000
                                }
                                """;

                server.expect(request -> assertThat(request.getURI().getPath())
                                .isEqualTo("/data/dwd_icon_eu_native/static/meta.json"))
                                .andRespond(withSuccess(responseBody, MediaType.APPLICATION_JSON));

                IconEuMetadataDto metadata = client.fetchIconEuMetadata();

                assertThat(metadata.getLastRunInitialisationTime()).isEqualTo(1797573600L);
                assertThat(metadata.getLastRunAvailabilityTime()).isEqualTo(1797575400L);
                assertThat(metadata.getUpdateIntervalSeconds()).isEqualTo(10800L);

                server.verify();
        }
}
