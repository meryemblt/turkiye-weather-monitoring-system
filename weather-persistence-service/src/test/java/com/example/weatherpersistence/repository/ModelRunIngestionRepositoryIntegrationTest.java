package com.example.weatherpersistence.repository;

import com.example.weatherpersistence.model.ReadyModelRun;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class ModelRunIngestionRepositoryIntegrationTest {

    @Autowired
    private ModelRunIngestionRepository repository;

    @Autowired
    private NamedParameterJdbcTemplate jdbcTemplate;

    @Test
    void registersRunUniquelyByInitialisationTime() {
        Instant runTime = newRunTime();
        try {
            assertTrue(registerRun(runTime));
            assertFalse(registerRun(runTime));
            assertEquals(1L, countRun(runTime));
        } finally {
            deleteRun(runTime);
        }
    }

    @Test
    void findsAndClaimsOnlyReadyRuns() {
        Instant now = Instant.now();
        Instant readyRun = newRunTime();
        Instant waitingRun = newRunTime();
        try {
            registerRun(readyRun, now.minusSeconds(30));
            registerRun(waitingRun, now.plusSeconds(3600));

            List<ReadyModelRun> readyRuns = repository.findRunsReadyForFetching(now, 10);
            assertTrue(readyRuns.stream().anyMatch(run -> run.runInitialisationTime().equals(readyRun)));
            assertFalse(readyRuns.stream().anyMatch(run -> run.runInitialisationTime().equals(waitingRun)));

            UUID requestId = UUID.randomUUID();
            assertTrue(repository.claimRunForFetching(readyRun, now, requestId));
            assertFalse(repository.claimRunForFetching(readyRun, now, UUID.randomUUID()));
            assertEquals("FETCHING", findStatus(readyRun));
            assertEquals(requestId, findActiveRequestId(readyRun));
        } finally {
            deleteRun(readyRun);
            deleteRun(waitingRun);
        }
    }

    @Test
    void schedulesRetryAndMarksRunFailed() {
        Instant runTime = newRunTime();
        try {
            registerRun(runTime);
            UUID requestId = UUID.randomUUID();
            assertTrue(repository.claimRunForFetching(runTime, Instant.now(), requestId));
            assertTrue(repository.scheduleRetry(runTime, requestId, Instant.now().plusSeconds(60), "temporary"));
            assertFalse(repository.scheduleRetry(runTime, requestId, Instant.now().plusSeconds(60), "duplicate"));
            assertNull(findActiveRequestId(runTime));
            assertEquals(1, findAttemptCount(runTime));
            UUID nextRequestId = UUID.randomUUID();
            assertTrue(repository.claimRunForFetching(runTime, Instant.now().plusSeconds(120), nextRequestId));
            assertFalse(repository.scheduleRetry(runTime, requestId, Instant.now().plusSeconds(180), "stale"));
            assertEquals(nextRequestId, findActiveRequestId(runTime));
            assertTrue(repository.markFailed(runTime, "terminal"));
            assertEquals("FAILED", findStatus(runTime));
            assertEquals("terminal", findLastError(runTime));
            assertNull(findActiveRequestId(runTime));
        } finally {
            deleteRun(runTime);
        }
    }

    @Test
    void runCompletesOnlyAfterPersistedProvinceCountReaches81() {
        Instant runTime = newRunTime();
        try {
            registerRun(runTime);
            assertTrue(repository.claimRunForFetching(runTime, Instant.now(), UUID.randomUUID()));

            for (int i = 0; i < 80; i++) {
                assertTrue(repository.incrementPersistedProvinceCount(runTime));
            }
            assertFalse(repository.markPersisted(runTime));
            assertTrue(repository.incrementPersistedProvinceCount(runTime));
            assertTrue(repository.markPersisted(runTime));
            assertFalse(repository.markPersisted(runTime));
            assertEquals("PERSISTED", findStatus(runTime));
            assertNull(findActiveRequestId(runTime));
        } finally {
            deleteRun(runTime);
        }
    }

    private Instant newRunTime() {
        return Instant.now().minus(Duration.ofHours(4)).truncatedTo(ChronoUnit.MICROS);
    }

    private boolean registerRun(Instant runTime) {
        return registerRun(runTime, Instant.now().minusSeconds(60));
    }

    private boolean registerRun(Instant runTime, Instant safeToFetchAt) {
        Instant availableAt = runTime.plusSeconds(600);
        return repository.registerRun(runTime, availableAt, safeToFetchAt);
    }

    private long countRun(Instant runTime) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM model_run_ingestion WHERE run_initialisation_time = :runTime",
                runParameters(runTime), Long.class);
    }

    private String findStatus(Instant runTime) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM model_run_ingestion WHERE run_initialisation_time = :runTime",
                runParameters(runTime), String.class);
    }

    private String findLastError(Instant runTime) {
        return jdbcTemplate.queryForObject(
                "SELECT last_error FROM model_run_ingestion WHERE run_initialisation_time = :runTime",
                runParameters(runTime), String.class);
    }

    private UUID findActiveRequestId(Instant runTime) {
        return jdbcTemplate.queryForObject(
                "SELECT active_request_id FROM model_run_ingestion WHERE run_initialisation_time = :runTime",
                runParameters(runTime), UUID.class);
    }

    private int findAttemptCount(Instant runTime) {
        return jdbcTemplate.queryForObject(
                "SELECT attempt_count FROM model_run_ingestion WHERE run_initialisation_time = :runTime",
                runParameters(runTime), Integer.class);
    }

    private MapSqlParameterSource runParameters(Instant runTime) {
        return new MapSqlParameterSource("runTime", runTime.atOffset(ZoneOffset.UTC));
    }

    private void deleteRun(Instant runTime) {
        jdbcTemplate.update("DELETE FROM model_run_ingestion WHERE run_initialisation_time = :runTime",
                runParameters(runTime));
    }
}
