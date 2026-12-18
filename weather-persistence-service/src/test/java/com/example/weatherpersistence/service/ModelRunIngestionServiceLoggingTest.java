package com.example.weatherpersistence.service;

import com.example.weatherpersistence.dto.ModelRunFetchFailedEvent;
import com.example.weatherpersistence.repository.ModelRunIngestionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.time.Instant;
import java.util.OptionalInt;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(OutputCaptureExtension.class)
class ModelRunIngestionServiceLoggingTest {

    private static final Instant RUN_TIME = Instant.parse("2026-12-11T06:00:00Z");

    @Test
    void logsRetryWaitWithEventRequestAndRunIdentifiers(CapturedOutput output) {
        ModelRunIngestionRepository repository = mock(ModelRunIngestionRepository.class);
        ModelRunIngestionService service = new ModelRunIngestionService(repository);
        ModelRunFetchFailedEvent event = event();
        when(repository.findAttemptCountForActiveRequest(RUN_TIME, event.requestId()))
                .thenReturn(OptionalInt.of(1));
        when(repository.scheduleRetry(eq(RUN_TIME), eq(event.requestId()), any(Instant.class),
                eq(event.errorMessage()))).thenReturn(true);

        service.handleFetchFailed(event);

        assertThat(output.getOut()).contains("outcome=RETRY_WAIT")
                .contains("Event ID: " + event.eventId())
                .contains("Request ID: " + event.requestId())
                .contains("Run: " + RUN_TIME);
    }

    @Test
    void logsFailedOutcomeAfterAttemptsAreExhausted(CapturedOutput output) {
        ModelRunIngestionRepository repository = mock(ModelRunIngestionRepository.class);
        ModelRunIngestionService service = new ModelRunIngestionService(repository);
        ModelRunFetchFailedEvent event = event();
        when(repository.findAttemptCountForActiveRequest(RUN_TIME, event.requestId()))
                .thenReturn(OptionalInt.of(4));
        when(repository.failExhaustedFetchingRun(RUN_TIME, event.requestId(), event.errorMessage()))
                .thenReturn(true);

        service.handleFetchFailed(event);

        verify(repository).failExhaustedFetchingRun(RUN_TIME, event.requestId(), event.errorMessage());
        assertThat(output.getOut()).contains("outcome=FAILED")
                .contains("Event ID: " + event.eventId())
                .contains("Request ID: " + event.requestId())
                .contains("Run: " + RUN_TIME);
    }

    @Test
    void logsDatabaseOperationFailureWithIdentifiers(CapturedOutput output) {
        ModelRunIngestionRepository repository = mock(ModelRunIngestionRepository.class);
        ModelRunIngestionService service = new ModelRunIngestionService(repository);
        ModelRunFetchFailedEvent event = event();
        when(repository.findAttemptCountForActiveRequest(RUN_TIME, event.requestId()))
                .thenThrow(new IllegalStateException("database unavailable"));

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> service.handleFetchFailed(event));

        assertThat(output.getOut()).contains("Failed to update model run after fetch failure")
                .contains("Event ID: " + event.eventId())
                .contains("Request ID: " + event.requestId())
                .contains("Run: " + RUN_TIME);
    }

    private ModelRunFetchFailedEvent event() {
        return new ModelRunFetchFailedEvent(UUID.randomUUID(), UUID.randomUUID(), RUN_TIME,
                Instant.now(), "temporary fetch failure");
    }
}
