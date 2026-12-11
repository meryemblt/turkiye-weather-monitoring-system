package com.example.weatherpersistence.service;

import com.example.weatherpersistence.dto.ModelRunFetchRequest;
import com.example.weatherpersistence.messaging.publisher.ModelRunFetchRequestPublisher;
import com.example.weatherpersistence.model.ModelRunStatus;
import com.example.weatherpersistence.model.ReadyModelRun;
import com.example.weatherpersistence.repository.ModelRunIngestionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ModelRunFetchDispatchServiceTest {

    @Mock
    private ModelRunIngestionRepository repository;

    @Mock
    private ModelRunFetchRequestPublisher publisher;

    @Test
    void claimsReadyRunAndPublishesFetchRequest() {
        Instant runTime = Instant.parse("2026-12-11T06:00:00Z");
        ReadyModelRun readyRun = readyRun(runTime, 0);
        when(repository.findRunsReadyForFetching(any(Instant.class), eq(10))).thenReturn(List.of(readyRun));
        when(repository.claimRunForFetching(eq(runTime), any(Instant.class), any())).thenReturn(true);

        service().dispatchReadyRuns(10);

        ArgumentCaptor<ModelRunFetchRequest> request = ArgumentCaptor.forClass(ModelRunFetchRequest.class);
        verify(publisher).publish(request.capture());
        assertThat(request.getValue().runInitialisationTime()).isEqualTo(runTime);
        assertThat(request.getValue().requestId()).isNotNull();
        assertThat(request.getValue().requestedAt()).isNotNull();
        verify(repository).claimRunForFetching(eq(runTime), any(Instant.class), eq(request.getValue().requestId()));
    }

    @Test
    void skipsRunWhenClaimFails() {
        Instant runTime = Instant.parse("2026-12-11T06:00:00Z");
        when(repository.findRunsReadyForFetching(any(Instant.class), eq(10)))
                .thenReturn(List.of(readyRun(runTime, 0)));
        when(repository.claimRunForFetching(eq(runTime), any(Instant.class), any()))
                .thenReturn(false);

        service().dispatchReadyRuns(10);

        verify(publisher, never()).publish(any());
        verify(repository, never()).scheduleRetry(any(), any(), any(), any());
    }

    @Test
    void schedulesExponentialRetryAndContinuesAfterPublishFailure() {
        List<ReadyModelRun> runs = List.of(
                readyRun(Instant.parse("2026-12-11T00:00:00Z"), 0),
                readyRun(Instant.parse("2026-12-11T03:00:00Z"), 1),
                readyRun(Instant.parse("2026-12-11T06:00:00Z"), 2),
                readyRun(Instant.parse("2026-12-11T09:00:00Z"), 3),
                readyRun(Instant.parse("2026-12-11T12:00:00Z"), 4));
        when(repository.findRunsReadyForFetching(any(Instant.class), eq(10))).thenReturn(runs);
        for (ReadyModelRun run : runs) {
            when(repository.claimRunForFetching(eq(run.runInitialisationTime()), any(Instant.class), any()))
                    .thenReturn(true);
        }
        doThrow(new IllegalStateException("broker unavailable"))
                .when(publisher).publish(any(ModelRunFetchRequest.class));
        when(repository.scheduleRetry(any(Instant.class), any(), any(Instant.class),
                eq("broker unavailable"))).thenReturn(true);

        Instant before = Instant.now();
        service().dispatchReadyRuns(10);
        Instant after = Instant.now();

        verify(publisher, org.mockito.Mockito.times(5)).publish(any(ModelRunFetchRequest.class));
        ArgumentCaptor<Instant> runTimes = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> retryTimes = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<java.util.UUID> requestIds = ArgumentCaptor.forClass(java.util.UUID.class);
        verify(repository, org.mockito.Mockito.times(5)).scheduleRetry(
                runTimes.capture(), requestIds.capture(), retryTimes.capture(), eq("broker unavailable"));
        long[] retryMinutes = {1, 2, 4, 8, 15};
        for (int i = 0; i < retryMinutes.length; i++) {
            assertThat(runTimes.getAllValues().get(i)).isEqualTo(runs.get(i).runInitialisationTime());
            Instant lowerBound = before.plus(Duration.ofMinutes(retryMinutes[i]));
            Instant upperBound = after.plus(Duration.ofMinutes(retryMinutes[i]));
            assertThat(retryTimes.getAllValues().get(i)).isBetween(lowerBound, upperBound);
        }
    }

    @Test
    void doesNothingWhenNoRunsAreReady() {
        when(repository.findRunsReadyForFetching(any(Instant.class), eq(10))).thenReturn(List.of());

        service().dispatchReadyRuns(10);

        verifyNoInteractions(publisher);
        verify(repository, never()).claimRunForFetching(any(), any(), any());
        verify(repository, never()).scheduleRetry(any(), any(), any(), any());
    }

    private ModelRunFetchDispatchService service() {
        return new ModelRunFetchDispatchService(repository, publisher);
    }

    private ReadyModelRun readyRun(Instant runTime, int attemptCount) {
        Instant availableAt = runTime.plus(Duration.ofMinutes(30));
        return new ReadyModelRun(runTime, availableAt,
                availableAt.plus(Duration.ofMinutes(10)),
                ModelRunStatus.DISCOVERED, attemptCount);
    }
}
