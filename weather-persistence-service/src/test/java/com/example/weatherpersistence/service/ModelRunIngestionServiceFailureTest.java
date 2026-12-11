package com.example.weatherpersistence.service;

import com.example.weatherpersistence.dto.ModelRunFetchFailedEvent;
import com.example.weatherpersistence.repository.ModelRunIngestionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.OptionalInt;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ModelRunIngestionServiceFailureTest {

    @Mock
    private ModelRunIngestionRepository repository;

    @Test
    void schedulesMatchingFailureUsingSharedExponentialBackoff() {
        ModelRunFetchFailedEvent event = event("API unavailable");
        when(repository.findAttemptCountForActiveRequest(event.runInitialisationTime(), event.requestId()))
                .thenReturn(OptionalInt.of(2));
        when(repository.scheduleRetry(eq(event.runInitialisationTime()), eq(event.requestId()),
                any(Instant.class), eq(event.errorMessage()))).thenReturn(true);
        Instant before = Instant.now();

        assertThat(new ModelRunIngestionService(repository).handleFetchFailed(event)).isTrue();

        Instant after = Instant.now();
        ArgumentCaptor<Instant> retryTime = ArgumentCaptor.forClass(Instant.class);
        verify(repository).scheduleRetry(eq(event.runInitialisationTime()), eq(event.requestId()),
                retryTime.capture(), eq("API unavailable"));
        assertThat(retryTime.getValue()).isBetween(
                before.plus(Duration.ofMinutes(4)), after.plus(Duration.ofMinutes(4)));
    }

    @Test
    void ignoresDuplicateOrStaleFailureWithoutSchedulingRetry() {
        ModelRunFetchFailedEvent event = event("API unavailable");
        when(repository.findAttemptCountForActiveRequest(event.runInitialisationTime(), event.requestId()))
                .thenReturn(OptionalInt.empty());

        assertFalse(new ModelRunIngestionService(repository).handleFetchFailed(event));

        verify(repository, never()).scheduleRetry(any(), any(), any(), any());
    }

    @Test
    void retryPolicyUsesOneTwoFourEightAndFifteenMinuteDelays() {
        assertThat(ModelRunRetryPolicy.retryDelay(0)).isEqualTo(Duration.ofMinutes(1));
        assertThat(ModelRunRetryPolicy.retryDelay(1)).isEqualTo(Duration.ofMinutes(2));
        assertThat(ModelRunRetryPolicy.retryDelay(2)).isEqualTo(Duration.ofMinutes(4));
        assertThat(ModelRunRetryPolicy.retryDelay(3)).isEqualTo(Duration.ofMinutes(8));
        assertThat(ModelRunRetryPolicy.retryDelay(4)).isEqualTo(Duration.ofMinutes(15));
        assertThat(ModelRunRetryPolicy.retryDelay(99)).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void rejectsInvalidFailureEvent() {
        assertThrows(IllegalArgumentException.class,
                () -> new ModelRunIngestionService(repository).handleFetchFailed(null));
    }

    private ModelRunFetchFailedEvent event(String message) {
        return new ModelRunFetchFailedEvent(UUID.randomUUID(), UUID.randomUUID(),
                Instant.parse("2026-12-11T06:00:00Z"), Instant.now(), message);
    }
}
