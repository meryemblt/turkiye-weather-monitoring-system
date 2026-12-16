
package com.example.weatherpersistence.service;

import com.example.weatherpersistence.dto.ModelRunDiscoveredEvent;
import com.example.weatherpersistence.dto.ModelRunFetchFailedEvent;
import com.example.weatherpersistence.repository.ModelRunIngestionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class ModelRunIngestionServiceIntegrationTest {

    @Autowired
    private ModelRunIngestionService ingestionService;

    @Autowired
    private ModelRunIngestionRepository repository;

    @Autowired
    private NamedParameterJdbcTemplate jdbcTemplate;

    @Test
    void registersFutureRunAsWaitingForAvailability() {

        ModelRunDiscoveredEvent event = createEvent(true);

        try {
            assertTrue(ingestionService.registerDiscoveredRun(event));

            assertEquals(
                    "WAITING_FOR_AVAILABILITY",
                    findStatus(event));

            assertEquals(0, findPersistedProvinceCount(event));

        } finally {
            deleteRun(event);
        }
    }

    @Test
    void registersReadyRunAsDiscovered() {

        ModelRunDiscoveredEvent event = createEvent(false);

        try {
            assertTrue(ingestionService.registerDiscoveredRun(event));

            assertEquals(
                    "DISCOVERED",
                    findStatus(event));

        } finally {
            deleteRun(event);
        }
    }

    @Test
    void ignoresDuplicateModelRun() {

        ModelRunDiscoveredEvent event = createEvent(true);

        try {
            assertTrue(ingestionService.registerDiscoveredRun(event));

            assertFalse(ingestionService.registerDiscoveredRun(event));

            assertEquals(1, countRuns(event));

        } finally {
            deleteRun(event);
        }
    }

    @Test
    void handlesFailuresWithRetryBackoffUntilFifthFailureIsTerminal() {
        Instant now = Instant.now();
        Instant runTime = now.minus(Duration.ofHours(4)).truncatedTo(ChronoUnit.MICROS);
        Instant availableAt = runTime.plusSeconds(600);

        assertTrue(repository.registerRun(runTime, availableAt, now.minusSeconds(60)));
        try {
            UUID requestId = UUID.randomUUID();
            assertTrue(repository.claimRunForFetching(runTime, now, requestId));

            for (int attempt = 0; attempt < 4; attempt++) {
                Instant before = Instant.now();
                ModelRunFetchFailedEvent failedEvent = new ModelRunFetchFailedEvent(
                        UUID.randomUUID(), requestId, runTime, Instant.now(), "failure " + (attempt + 1));
                assertTrue(ingestionService.handleFetchFailed(failedEvent));
                Instant after = Instant.now();

                assertEquals("RETRY_WAIT", runStatus(runTime));
                assertEquals(attempt + 1, attemptCount(runTime));
                assertNull(activeRequestId(runTime));
                assertEquals("failure " + (attempt + 1), lastError(runTime));

                Instant nextRetryAt = nextRetryAt(runTime).toInstant();
                Duration expectedDelay = ModelRunRetryPolicy.retryDelay(attempt);
                assertFalse(nextRetryAt.isBefore(before.plus(expectedDelay)));
                assertFalse(nextRetryAt.isAfter(after.plus(expectedDelay)));

                requestId = UUID.randomUUID();
                assertTrue(repository.claimRunForFetching(runTime, nextRetryAt.plusSeconds(1), requestId));
                assertEquals("FETCHING", runStatus(runTime));
            }

            ModelRunFetchFailedEvent fifthFailure = new ModelRunFetchFailedEvent(
                    UUID.randomUUID(), requestId, runTime, Instant.now(), "failure 5");
            assertTrue(ingestionService.handleFetchFailed(fifthFailure));

            assertEquals("FAILED", runStatus(runTime));
            assertEquals(5, attemptCount(runTime));
            assertNull(activeRequestId(runTime));
            assertNull(nextRetryAt(runTime));
            assertEquals("failure 5", lastError(runTime));
            assertFalse(repository.claimRunForFetching(
                    runTime, Instant.now().plus(Duration.ofDays(1)), UUID.randomUUID()));
        } finally {
            deleteRunRow(runTime);
        }
    }

    @Test
    void ignoresDuplicateFailureEventWithoutChangingRetryState() {
        Instant now = Instant.now();
        Instant runTime = now.minus(Duration.ofHours(4)).truncatedTo(ChronoUnit.MICROS);
        Instant availableAt = runTime.plusSeconds(600);

        assertTrue(repository.registerRun(runTime, availableAt, now.minusSeconds(60)));
        try {
            UUID requestId = UUID.randomUUID();
            assertTrue(repository.claimRunForFetching(runTime, now, requestId));

            ModelRunFetchFailedEvent event = new ModelRunFetchFailedEvent(
                    UUID.randomUUID(), requestId, runTime, Instant.now(), "temporary failure");

            assertTrue(ingestionService.handleFetchFailed(event));
            assertEquals("RETRY_WAIT", runStatus(runTime));
            assertEquals(1, attemptCount(runTime));
            assertNull(activeRequestId(runTime));
            OffsetDateTime retryAtAfterFirst = nextRetryAt(runTime);
            String errorAfterFirst = lastError(runTime);
            OffsetDateTime updatedAtAfterFirst = updatedAt(runTime);
            assertEquals("temporary failure", errorAfterFirst);

            assertFalse(ingestionService.handleFetchFailed(event));

            assertEquals("RETRY_WAIT", runStatus(runTime));
            assertEquals(1, attemptCount(runTime));
            assertNull(activeRequestId(runTime));
            assertEquals(retryAtAfterFirst, nextRetryAt(runTime));
            assertEquals(errorAfterFirst, lastError(runTime));
            assertEquals(updatedAtAfterFirst, updatedAt(runTime));
        } finally {
            deleteRunRow(runTime);
        }
    }

    @Test
    void ignoresFailureEventForOldRequestIdAfterRetryClaim() {
        Instant now = Instant.now();
        Instant runTime = now.minus(Duration.ofHours(4)).truncatedTo(ChronoUnit.MICROS).minusSeconds(10);
        Instant availableAt = runTime.plusSeconds(600);

        assertTrue(repository.registerRun(runTime, availableAt, now.minusSeconds(60)));
        try {
            UUID firstRequestId = UUID.randomUUID();
            assertTrue(repository.claimRunForFetching(runTime, now, firstRequestId));
            assertTrue(ingestionService.handleFetchFailed(new ModelRunFetchFailedEvent(
                    UUID.randomUUID(), firstRequestId, runTime, Instant.now(), "first failure")));

            UUID secondRequestId = UUID.randomUUID();
            assertTrue(repository.claimRunForFetching(
                    runTime, nextRetryAt(runTime).toInstant().plusSeconds(1), secondRequestId));
            assertEquals("FETCHING", runStatus(runTime));

            assertFalse(ingestionService.handleFetchFailed(new ModelRunFetchFailedEvent(
                    UUID.randomUUID(), firstRequestId, runTime, Instant.now(), "old failure")));
            assertEquals("FETCHING", runStatus(runTime));
            assertEquals(secondRequestId, activeRequestId(runTime));
            assertEquals(1, attemptCount(runTime));
            assertEquals("first failure", lastError(runTime));

            assertTrue(ingestionService.handleFetchFailed(new ModelRunFetchFailedEvent(
                    UUID.randomUUID(), secondRequestId, runTime, Instant.now(), "second failure")));
            assertEquals("RETRY_WAIT", runStatus(runTime));
            assertEquals(2, attemptCount(runTime));
            assertNull(activeRequestId(runTime));
            assertEquals("second failure", lastError(runTime));
        } finally {
            deleteRunRow(runTime);
        }
    }

    private ModelRunDiscoveredEvent createEvent(boolean futureRun) {

        Instant now = Instant.now();

        Instant runTime = now.minusSeconds(7200)
                .truncatedTo(ChronoUnit.MICROS);

        Instant availableAt = runTime.plusSeconds(600);

        Instant safeToFetchAt = futureRun
                ? now.plusSeconds(3600)
                : now.minusSeconds(60);

        return new ModelRunDiscoveredEvent(
                UUID.randomUUID(),
                runTime,
                availableAt,
                safeToFetchAt);
    }

    private String findStatus(ModelRunDiscoveredEvent event) {

        return jdbcTemplate.queryForObject(
                """
                        SELECT status
                        FROM model_run_ingestion
                        WHERE run_initialisation_time = :runInitialisationTime
                        """,
                parameters(event),
                String.class);
    }

    private int findPersistedProvinceCount(
            ModelRunDiscoveredEvent event) {

        return jdbcTemplate.queryForObject(
                """
                        SELECT persisted_province_count::integer
                        FROM model_run_ingestion
                        WHERE run_initialisation_time = :runInitialisationTime
                        """,
                parameters(event),
                Integer.class);
    }

    private long countRuns(ModelRunDiscoveredEvent event) {

        return jdbcTemplate.queryForObject(
                """
                        SELECT COUNT(*)
                        FROM model_run_ingestion
                        WHERE run_initialisation_time = :runInitialisationTime
                        """,
                parameters(event),
                Long.class);
    }

    private MapSqlParameterSource parameters(
            ModelRunDiscoveredEvent event) {

        return new MapSqlParameterSource()
                .addValue(
                        "runInitialisationTime",
                        event.runInitialisationTime()
                                .atOffset(ZoneOffset.UTC));
    }

    private void deleteRun(ModelRunDiscoveredEvent event) {

        jdbcTemplate.update(
                """
                        DELETE FROM model_run_ingestion
                        WHERE run_initialisation_time = :runInitialisationTime
                        """,
                parameters(event));
    }

    private String runStatus(Instant runTime) {
        return jdbcTemplate.queryForObject(
                """
                        SELECT status
                        FROM model_run_ingestion
                        WHERE run_initialisation_time = :runInitialisationTime
                        """,
                rowParameters(runTime), String.class);
    }

    private int attemptCount(Instant runTime) {
        return jdbcTemplate.queryForObject(
                """
                        SELECT attempt_count
                        FROM model_run_ingestion
                        WHERE run_initialisation_time = :runInitialisationTime
                        """,
                rowParameters(runTime), Integer.class);
    }

    private UUID activeRequestId(Instant runTime) {
        return jdbcTemplate.queryForObject(
                """
                        SELECT active_request_id
                        FROM model_run_ingestion
                        WHERE run_initialisation_time = :runInitialisationTime
                        """,
                rowParameters(runTime), UUID.class);
    }

    private OffsetDateTime nextRetryAt(Instant runTime) {
        return jdbcTemplate.queryForObject(
                """
                        SELECT next_retry_at
                        FROM model_run_ingestion
                        WHERE run_initialisation_time = :runInitialisationTime
                        """,
                rowParameters(runTime), OffsetDateTime.class);
    }

    private String lastError(Instant runTime) {
        return jdbcTemplate.queryForObject(
                """
                        SELECT last_error
                        FROM model_run_ingestion
                        WHERE run_initialisation_time = :runInitialisationTime
                        """,
                rowParameters(runTime), String.class);
    }

    private OffsetDateTime updatedAt(Instant runTime) {
        return jdbcTemplate.queryForObject(
                """
                        SELECT updated_at
                        FROM model_run_ingestion
                        WHERE run_initialisation_time = :runInitialisationTime
                        """,
                rowParameters(runTime), OffsetDateTime.class);
    }

    private MapSqlParameterSource rowParameters(Instant runTime) {
        return new MapSqlParameterSource(
                "runInitialisationTime", runTime.atOffset(ZoneOffset.UTC));
    }

    private void deleteRunRow(Instant runTime) {
        jdbcTemplate.update(
                """
                        DELETE FROM model_run_ingestion
                        WHERE run_initialisation_time = :runInitialisationTime
                        """,
                rowParameters(runTime));
    }
}
