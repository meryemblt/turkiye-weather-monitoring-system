
package com.example.weathercollector.monitor;

import com.example.weathercollector.dto.IconEuMetadataDto;
import com.example.weathercollector.model.ModelRunCandidate;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModelRunMonitorTest {

        private final ModelRunMonitor monitor = new ModelRunMonitor();

        private final Instant runTime = Instant.parse("2026-12-04T06:00:00Z");

        private final Instant availableAt = Instant.parse("2026-12-04T09:24:32Z");

        private final Instant safeToFetchAt = availableAt.plus(Duration.ofMinutes(10));

        private IconEuMetadataDto createMetadata() {
                IconEuMetadataDto metadata = new IconEuMetadataDto();

                metadata.setLastRunInitialisationTime(runTime.getEpochSecond());
                metadata.setLastRunAvailabilityTime(availableAt.getEpochSecond());
                metadata.setUpdateIntervalSeconds(10800L);

                return metadata;
        }

        @Test
        void shouldReturnRunWhenDataIsAvailable() {

                Optional<ModelRunCandidate> result = monitor.findReadyRun(
                                createMetadata(),
                                null,
                                safeToFetchAt);

                assertThat(result).isPresent();

                assertThat(result.get().runInitialisationTime())
                                .isEqualTo(runTime);

                assertThat(result.get().availableAt())
                                .isEqualTo(availableAt);

                assertThat(result.get().safeToFetchAt())
                                .isEqualTo(safeToFetchAt);
        }

        @Test
        void shouldNotReturnRunBeforeAvailabilityBufferExpires() {

                Instant currentTime = safeToFetchAt.minusSeconds(1);

                Optional<ModelRunCandidate> result = monitor.findReadyRun(
                                createMetadata(),
                                null,
                                currentTime);

                assertThat(result).isEmpty();
        }

        @Test
        void shouldNotReturnAlreadyProcessedRun() {

                Instant lastProcessedRun = runTime;

                Optional<ModelRunCandidate> result = monitor.findReadyRun(
                                createMetadata(),
                                lastProcessedRun,
                                safeToFetchAt);

                assertThat(result).isEmpty();
        }

        @Test
        void shouldNotReturnOlderRun() {

                Instant lastProcessedRun = runTime.plus(Duration.ofHours(3));

                Optional<ModelRunCandidate> result = monitor.findReadyRun(
                                createMetadata(),
                                lastProcessedRun,
                                safeToFetchAt);

                assertThat(result).isEmpty();
        }

        @Test
        void shouldThrowExceptionWhenMetadataIsMissing() {

                assertThatThrownBy(() -> monitor.findReadyRun(
                                null,
                                null,
                                safeToFetchAt)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void shouldRejectInvalidAvailabilityTime() {

                IconEuMetadataDto metadata = createMetadata();

                metadata.setLastRunAvailabilityTime(
                                runTime.minusSeconds(60).getEpochSecond());

                assertThatThrownBy(() -> monitor.findReadyRun(
                                metadata,
                                null,
                                safeToFetchAt)).isInstanceOf(IllegalStateException.class);
        }
}
