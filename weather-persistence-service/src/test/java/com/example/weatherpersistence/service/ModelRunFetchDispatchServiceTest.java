package com.example.weatherpersistence.service;

import com.example.weatherpersistence.dto.ModelRunFetchRequest;
import com.example.weatherpersistence.messaging.publisher.ModelRunFetchRequestPublisher;
import com.example.weatherpersistence.model.ReadyModelRun;
import com.example.weatherpersistence.model.StaleFetchingRun;
import com.example.weatherpersistence.repository.ModelRunIngestionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class ModelRunFetchDispatchServiceTest {

    private static final long STALE_TIMEOUT_MS = 900_000L;

    @Mock
    private ModelRunIngestionRepository repository;

    @Mock
    private ModelRunFetchRequestPublisher publisher;

    private ModelRunFetchDispatchService service() {
        return new ModelRunFetchDispatchService(repository, publisher, STALE_TIMEOUT_MS);
    }

    @Test
    void recoversStalePartialRunUsingExistingRetryPolicy() {
        Instant runTime = Instant.parse("2026-12-16T06:00:00Z");
        UUID requestId = UUID.randomUUID();
        StaleFetchingRun staleRun = new StaleFetchingRun(runTime, requestId, 2, 10, 81);
        when(repository.findStaleFetchingRuns(any(Instant.class), eq(10)))
                .thenReturn(List.of(staleRun));
        when(repository.findRunsReadyForFetching(any(Instant.class), eq(10)))
                .thenReturn(List.of());
        when(repository.recoverStaleFetchingRun(
                eq(runTime), eq(requestId), any(Instant.class), anyString(), any(Instant.class)))
                .thenReturn(true);

        Instant before = Instant.now();
        service().dispatchReadyRuns(10);
        Instant after = Instant.now();

        ArgumentCaptor<Instant> nextRetryCaptor = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> staleBeforeCaptor = ArgumentCaptor.forClass(Instant.class);
        verify(repository).recoverStaleFetchingRun(
                eq(runTime), eq(requestId), nextRetryCaptor.capture(), anyString(),
                staleBeforeCaptor.capture());

        Duration expectedDelay = ModelRunRetryPolicy.retryDelay(2);
        assertFalse(nextRetryCaptor.getValue().isBefore(before.plus(expectedDelay)));
        assertFalse(nextRetryCaptor.getValue().isAfter(after.plus(expectedDelay)));
        assertFalse(staleBeforeCaptor.getValue().isBefore(before.minusMillis(STALE_TIMEOUT_MS)));
        assertFalse(staleBeforeCaptor.getValue().isAfter(after.minusMillis(STALE_TIMEOUT_MS)));

        verify(repository, never()).finalizeStaleFetchingRun(any(), any(), any());
        verify(repository, never()).failStaleFetchingRun(any(), any(), anyString(), any());
        verify(repository, never()).failExhaustedFetchingRun(any(), any(), anyString());
        verifyNoInteractions(publisher);
    }

    @Test
    void finalizesStaleFullRunWithCasProtection() {
        Instant runTime = Instant.parse("2026-12-16T06:00:00Z");
        UUID requestId = UUID.randomUUID();
        StaleFetchingRun staleRun = new StaleFetchingRun(runTime, requestId, 4, 81, 81);
        when(repository.findStaleFetchingRuns(any(Instant.class), eq(10)))
                .thenReturn(List.of(staleRun));
        when(repository.findRunsReadyForFetching(any(Instant.class), eq(10)))
                .thenReturn(List.of());
        when(repository.finalizeStaleFetchingRun(eq(runTime), eq(requestId), any(Instant.class)))
                .thenReturn(true);

        service().dispatchReadyRuns(10);

        verify(repository).finalizeStaleFetchingRun(eq(runTime), eq(requestId), any(Instant.class));
        verify(repository, never()).recoverStaleFetchingRun(
                any(), any(), any(), anyString(), any());
        verify(repository, never()).failStaleFetchingRun(any(), any(), anyString(), any());
        verifyNoInteractions(publisher);
    }

    @Test
    void staleFifthFailureMarksRunFailedWithoutSchedulingAnotherRetry() {
        Instant runTime = Instant.parse("2026-12-16T06:00:00Z");
        UUID requestId = UUID.randomUUID();
        StaleFetchingRun staleRun = new StaleFetchingRun(runTime, requestId, 4, 10, 81);
        when(repository.findStaleFetchingRuns(any(Instant.class), eq(10)))
                .thenReturn(List.of(staleRun));
        when(repository.findRunsReadyForFetching(any(Instant.class), eq(10)))
                .thenReturn(List.of());
        when(repository.failStaleFetchingRun(eq(runTime), eq(requestId), anyString(), any(Instant.class)))
                .thenReturn(true);

        service().dispatchReadyRuns(10);

        verify(repository).failStaleFetchingRun(
                eq(runTime), eq(requestId), anyString(), any(Instant.class));
        verify(repository, never()).recoverStaleFetchingRun(
                any(), any(), any(), anyString(), any());
        verify(repository, never()).finalizeStaleFetchingRun(any(), any(), any());
        verifyNoInteractions(publisher);
    }

    @Test
    void skipsStaleRunWithNullActiveRequestId() {
        Instant runTime = Instant.parse("2026-12-16T06:00:00Z");
        StaleFetchingRun staleRun = new StaleFetchingRun(runTime, null, 0, 10, 81);
        when(repository.findStaleFetchingRuns(any(Instant.class), eq(10)))
                .thenReturn(List.of(staleRun));
        when(repository.findRunsReadyForFetching(any(Instant.class), eq(10)))
                .thenReturn(List.of());

        service().dispatchReadyRuns(10);

        verify(repository, never()).recoverStaleFetchingRun(
                any(), any(), any(), anyString(), any());
        verify(repository, never()).finalizeStaleFetchingRun(any(), any(), any());
        verify(repository, never()).failStaleFetchingRun(any(), any(), anyString(), any());
        verify(repository, never()).failExhaustedFetchingRun(any(), any(), anyString());
        verifyNoInteractions(publisher);
    }

    @Test
    void logsStaleRecoveryDatabaseFailureWithRequestAndRunIdentifiers(CapturedOutput output) {
        Instant runTime = Instant.parse("2026-12-16T06:00:00Z");
        UUID requestId = UUID.randomUUID();
        StaleFetchingRun staleRun = new StaleFetchingRun(runTime, requestId, 2, 10, 81);
        when(repository.findStaleFetchingRuns(any(Instant.class), eq(10))).thenReturn(List.of(staleRun));
        when(repository.recoverStaleFetchingRun(
                eq(runTime), eq(requestId), any(Instant.class), anyString(), any(Instant.class)))
                .thenThrow(new IllegalStateException("database unavailable"));

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> service().dispatchReadyRuns(10));

        org.assertj.core.api.Assertions.assertThat(output.getOut())
                .contains("Failed to recover stale model run")
                .contains("Request ID: " + requestId)
                .contains("Run: " + runTime);
    }

    @Test
    void publishFailureSchedulesRetryUsingObservedAttemptCount() {
        Instant runTime = Instant.parse("2026-12-16T06:00:00Z");
        Instant availableAt = runTime.plusSeconds(600);
        Instant safeToFetchAt = Instant.now().minusSeconds(60);
        ReadyModelRun readyRun = new ReadyModelRun(
                runTime, availableAt, safeToFetchAt,
                com.example.weatherpersistence.model.ModelRunStatus.DISCOVERED, 1);

        when(repository.findStaleFetchingRuns(any(Instant.class), eq(10)))
                .thenReturn(List.of());
        when(repository.findRunsReadyForFetching(any(Instant.class), eq(10)))
                .thenReturn(List.of(readyRun));
        when(repository.claimRunForFetching(eq(runTime), any(Instant.class), any(UUID.class)))
                .thenReturn(true);
        doThrow(new RuntimeException("broker down")).when(publisher).publish(any(ModelRunFetchRequest.class));
        when(repository.scheduleRetry(
                eq(runTime), any(UUID.class), any(Instant.class), eq("broker down")))
                .thenReturn(true);

        Instant before = Instant.now();
        service().dispatchReadyRuns(10);
        Instant after = Instant.now();

        ArgumentCaptor<UUID> requestIdCaptor = ArgumentCaptor.forClass(UUID.class);
        verify(repository).claimRunForFetching(
                eq(runTime), any(Instant.class), requestIdCaptor.capture());
        ArgumentCaptor<Instant> nextRetryCaptor = ArgumentCaptor.forClass(Instant.class);
        verify(repository).scheduleRetry(
                eq(runTime), eq(requestIdCaptor.getValue()), nextRetryCaptor.capture(),
                eq("broker down"));

        Duration expectedDelay = ModelRunRetryPolicy.retryDelay(1);
        assertFalse(nextRetryCaptor.getValue().isBefore(before.plus(expectedDelay)));
        assertFalse(nextRetryCaptor.getValue().isAfter(after.plus(expectedDelay)));
        verify(repository, never()).failExhaustedFetchingRun(any(), any(), anyString());
    }

    @Test
    void publishFailureOnFifthAttemptMarksFailedWithoutSchedulingRetry() {
        Instant runTime = Instant.parse("2026-12-16T06:00:00Z");
        Instant availableAt = runTime.plusSeconds(600);
        Instant safeToFetchAt = Instant.now().minusSeconds(60);
        ReadyModelRun readyRun = new ReadyModelRun(
                runTime, availableAt, safeToFetchAt,
                com.example.weatherpersistence.model.ModelRunStatus.RETRY_WAIT, 4);

        when(repository.findStaleFetchingRuns(any(Instant.class), eq(10)))
                .thenReturn(List.of());
        when(repository.findRunsReadyForFetching(any(Instant.class), eq(10)))
                .thenReturn(List.of(readyRun));
        when(repository.claimRunForFetching(eq(runTime), any(Instant.class), any(UUID.class)))
                .thenReturn(true);
        doThrow(new RuntimeException("broker down")).when(publisher).publish(any(ModelRunFetchRequest.class));
        when(repository.failExhaustedFetchingRun(eq(runTime), any(UUID.class), eq("broker down")))
                .thenReturn(true);

        service().dispatchReadyRuns(10);

        ArgumentCaptor<UUID> requestIdCaptor = ArgumentCaptor.forClass(UUID.class);
        verify(repository).claimRunForFetching(
                eq(runTime), any(Instant.class), requestIdCaptor.capture());
        assertNotNull(requestIdCaptor.getValue());
        verify(repository).failExhaustedFetchingRun(
                eq(runTime), eq(requestIdCaptor.getValue()), eq("broker down"));
        verify(repository, never()).scheduleRetry(any(), any(), any(), anyString());
    }
}
