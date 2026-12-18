
package com.example.weathercollector.monitor;

import com.example.weathercollector.messaging.publisher.ModelRunEventPublisher;
import com.example.weathercollector.model.ModelRunCandidate;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class IconEuModelRunSchedulerTest {

    private IconEuModelRunDetectionService detectionService;
    private ModelRunEventPublisher eventPublisher;
    private SimpleMeterRegistry meterRegistry;
    private IconEuModelRunScheduler scheduler;

    @BeforeEach
    void setUp() {
        detectionService = mock(IconEuModelRunDetectionService.class);
        eventPublisher = mock(ModelRunEventPublisher.class);
        meterRegistry = new SimpleMeterRegistry();

        scheduler = new IconEuModelRunScheduler(
                detectionService, eventPublisher, meterRegistry);
    }

    @AfterEach
    void tearDown() {
        meterRegistry.close();
    }

    @Test
    void countsSuccessfulMetadataCheckWithoutNewRun() {
        when(detectionService.checkForNewRun(null))
                .thenReturn(Optional.empty());

        scheduler.checkForNewModelRun();

        assertThat(counter("weather.model_run.metadata.success")).isEqualTo(1);
        assertThat(counter("weather.model_run.metadata.failure")).isZero();
        assertThat(counter("weather.model_run.discovered")).isZero();
        assertThat(timerCount()).isEqualTo(1);

        verifyNoInteractions(eventPublisher);
    }

    @Test
    void countsDiscoveredRunAndPublishesEvent() {
        Instant runTime = Instant.parse("2026-12-18T06:00:00Z");
        ModelRunCandidate candidate = new ModelRunCandidate(
                runTime,
                runTime.plusSeconds(3600),
                runTime.plusSeconds(4200));

        when(detectionService.checkForNewRun(null))
                .thenReturn(Optional.of(candidate))
                .thenReturn(Optional.empty());

        scheduler.checkForNewModelRun();
        scheduler.checkForNewModelRun();

        verify(eventPublisher).publish(any());

        assertThat(counter("weather.model_run.metadata.success")).isEqualTo(2);
        assertThat(counter("weather.model_run.metadata.failure")).isZero();
        assertThat(counter("weather.model_run.discovered")).isEqualTo(1);
        assertThat(timerCount()).isEqualTo(2);

        verify(detectionService).checkForNewRun(runTime);
    }

    @Test
    void countsMetadataFailureAndContinuesOnNextInvocation() {
        when(detectionService.checkForNewRun(null))
                .thenThrow(new IllegalStateException("Metadata unavailable"))
                .thenReturn(Optional.empty());

        scheduler.checkForNewModelRun();
        scheduler.checkForNewModelRun();

        assertThat(counter("weather.model_run.metadata.success")).isEqualTo(1);
        assertThat(counter("weather.model_run.metadata.failure")).isEqualTo(1);
        assertThat(counter("weather.model_run.discovered")).isZero();
        assertThat(timerCount()).isEqualTo(2);

        verifyNoInteractions(eventPublisher);
    }

    @Test
    void countsPublishFailureWithoutMarkingMetadataCheckAsFailed() {
        Instant runTime = Instant.parse("2026-12-18T06:00:00Z");
        ModelRunCandidate candidate = new ModelRunCandidate(
                runTime, runTime.plusSeconds(3600), runTime.plusSeconds(4200));

        when(detectionService.checkForNewRun(null))
                .thenReturn(Optional.of(candidate))
                .thenReturn(Optional.empty());

        doThrow(new IllegalStateException("RabbitMQ unavailable"))
                .when(eventPublisher).publish(any());

        scheduler.checkForNewModelRun();
        scheduler.checkForNewModelRun();

        assertThat(counter("weather.model_run.metadata.success")).isEqualTo(2);
        assertThat(counter("weather.model_run.metadata.failure")).isZero();
        assertThat(counter("weather.model_run.discovered")).isEqualTo(1);
        assertThat(counter("weather.model_run.publish.failure")).isEqualTo(1);
        assertThat(timerCount()).isEqualTo(2);

        verify(detectionService, times(2)).checkForNewRun(null);
    }

    private double counter(String name) {
        return meterRegistry.get(name).counter().count();
    }

    private long timerCount() {
        return meterRegistry.get("weather.model_run.metadata.duration").timer().count();
    }
}
