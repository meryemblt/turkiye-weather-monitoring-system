package com.example.weathercollector;

import com.example.weathercollector.client.OpenMeteoClient;
import com.example.weathercollector.dto.IconEuMetadataDto;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class OpenMeteoClientMetadataTest {

        @Test
        void shouldFetchIconEuMetadata() {

                OpenMeteoClient client = new OpenMeteoClient(
                                RestClient.builder());

                IconEuMetadataDto metadata = client.fetchIconEuMetadata();

                assertThat(metadata).isNotNull();

                assertThat(metadata.getLastRunInitialisationTime())
                                .isNotNull()
                                .isPositive();

                assertThat(metadata.getLastRunAvailabilityTime())
                                .isNotNull()
                                .isPositive();

                assertThat(metadata.getUpdateIntervalSeconds())
                                .isEqualTo(10800L);

                System.out.println("Model run: " + Instant.ofEpochSecond(
                                metadata.getLastRunInitialisationTime()));

                System.out.println("Available at: " + Instant.ofEpochSecond(
                                metadata.getLastRunAvailabilityTime()));

                System.out.println("Update interval: " + metadata.getUpdateIntervalSeconds());

                System.out.println("Metadata test successful.");
        }
}