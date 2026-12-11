package com.example.weatherpersistence.consumer;

import com.example.weatherpersistence.dto.ModelRunFetchFailedEvent;
import com.example.weatherpersistence.service.ModelRunIngestionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ModelRunFetchFailedMessageConsumerTest {

    @Mock
    private ModelRunIngestionService service;

    @Test
    void delegatesValidEventToIngestionService() {
        ModelRunFetchFailedEvent event = event("fetch failed");
        when(service.handleFetchFailed(event)).thenReturn(true);

        new ModelRunFetchFailedMessageConsumer(service).consume(event);

        verify(service).handleFetchFailed(event);
    }

    @Test
    void rejectsInvalidEventWithoutCallingService() {
        assertThrows(IllegalArgumentException.class,
                () -> new ModelRunFetchFailedMessageConsumer(service).consume(null));
        assertThrows(IllegalArgumentException.class,
                () -> new ModelRunFetchFailedMessageConsumer(service).consume(event(" ")));
        verifyNoInteractions(service);
    }

    @Test
    void acknowledgesDuplicateAsIgnoredWhenServiceReturnsFalse() {
        ModelRunFetchFailedEvent event = event("fetch failed");
        when(service.handleFetchFailed(event)).thenReturn(false);

        new ModelRunFetchFailedMessageConsumer(service).consume(event);

        verify(service).handleFetchFailed(event);
    }

    private ModelRunFetchFailedEvent event(String error) {
        return new ModelRunFetchFailedEvent(UUID.randomUUID(), UUID.randomUUID(),
                Instant.parse("2026-12-11T06:00:00Z"), Instant.now(), error);
    }
}
