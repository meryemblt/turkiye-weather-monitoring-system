package com.example.weatherpersistence.repository;

import com.example.weatherpersistence.model.ReadyModelRun;
import com.example.weatherpersistence.model.StaleFetchingRun;
import com.example.weatherpersistence.service.ModelRunRetryPolicy;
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

    @Test
    void findsOnlyStaleFetchingRunsIncludingNullRequestIdsForSkipping() {
        Instant base = Instant.now().minusSeconds(4 * 3600L).truncatedTo(ChronoUnit.MICROS);
        Instant staleRun = base;
        Instant freshRun = base.minusSeconds(1);
        Instant retryRun = base.minusSeconds(2);
        Instant nullRequestRun = base.minusSeconds(3);
        try {
            registerRun(staleRun);
            registerRun(freshRun);
            registerRun(retryRun);
            registerRun(nullRequestRun);

            UUID staleRequestId = UUID.randomUUID();
            assertTrue(repository.claimRunForFetching(staleRun, Instant.now(), staleRequestId));
            assertTrue(repository.claimRunForFetching(freshRun, Instant.now(), UUID.randomUUID()));
            UUID retryRequestId = UUID.randomUUID();
            assertTrue(repository.claimRunForFetching(retryRun, Instant.now(), retryRequestId));
            assertTrue(repository.scheduleRetry(
                    retryRun, retryRequestId, Instant.now().plusSeconds(60), "retry"));
            assertTrue(repository.claimRunForFetching(
                    nullRequestRun, Instant.now(), UUID.randomUUID()));

            Instant now = Instant.now();
            Instant staleBefore = now.minusSeconds(900);
            setUpdatedAt(staleRun, now.minusSeconds(1200));
            setUpdatedAt(freshRun, now.minusSeconds(60));
            setUpdatedAt(retryRun, now.minusSeconds(1200));
            setUpdatedAt(nullRequestRun, now.minusSeconds(1200));
            setActiveRequestId(nullRequestRun, null);

            List<StaleFetchingRun> staleRuns = repository.findStaleFetchingRuns(staleBefore, 10);
            List<Instant> staleRunTimes = staleRuns.stream()
                    .map(StaleFetchingRun::runInitialisationTime)
                    .toList();

            assertTrue(staleRunTimes.contains(staleRun));
            assertTrue(staleRunTimes.contains(nullRequestRun));
            assertFalse(staleRunTimes.contains(freshRun));
            assertFalse(staleRunTimes.contains(retryRun));

            StaleFetchingRun staleCandidate = staleRuns.stream()
                    .filter(run -> run.runInitialisationTime().equals(staleRun))
                    .findFirst()
                    .orElseThrow();
            assertEquals(staleRequestId, staleCandidate.requestId());

            StaleFetchingRun nullCandidate = staleRuns.stream()
                    .filter(run -> run.runInitialisationTime().equals(nullRequestRun))
                    .findFirst()
                    .orElseThrow();
            assertNull(nullCandidate.requestId());
            assertTrue(staleRunTimes.indexOf(staleRun) < staleRunTimes.indexOf(nullRequestRun));
        } finally {
            deleteRun(staleRun);
            deleteRun(freshRun);
            deleteRun(retryRun);
            deleteRun(nullRequestRun);
        }
    }

    @Test
    void recoversStalePartialFetchingRunWithCasAndRejectsOldRequest() {
        Instant runTime = newRunTime();
        try {
            registerRun(runTime);
            UUID requestId = UUID.randomUUID();
            assertTrue(repository.claimRunForFetching(runTime, Instant.now(), requestId));
            assertTrue(repository.incrementPersistedProvinceCount(runTime));
            assertTrue(repository.incrementPersistedProvinceCount(runTime));

            Instant now = Instant.now();
            Instant staleBefore = now.minusSeconds(900);
            setUpdatedAt(runTime, now.minusSeconds(1200));

            StaleFetchingRun candidate = repository.findStaleFetchingRuns(staleBefore, 10).stream()
                    .filter(run -> run.runInitialisationTime().equals(runTime))
                    .findFirst()
                    .orElseThrow();
            assertEquals(requestId, candidate.requestId());
            assertEquals(0, candidate.attemptCount());
            assertEquals(2, candidate.persistedProvinceCount());
            assertEquals(81, candidate.expectedProvinceCount());

            Instant nextRetryAt = now.plus(ModelRunRetryPolicy.retryDelay(candidate.attemptCount()));
            assertTrue(repository.recoverStaleFetchingRun(
                    runTime, requestId, nextRetryAt, "stale", staleBefore));
            assertFalse(repository.recoverStaleFetchingRun(
                    runTime, requestId, nextRetryAt, "duplicate", staleBefore));

            assertEquals("RETRY_WAIT", findStatus(runTime));
            assertEquals(1, findAttemptCount(runTime));
            assertNull(findActiveRequestId(runTime));
            assertEquals(2, findPersistedProvinceCount(runTime));
            assertEquals("stale", findLastError(runTime));
            Instant resumedRetryAt = findNextRetryAt(runTime).toInstant();
            assertTrue(Duration.between(nextRetryAt, resumedRetryAt).abs()
                    .compareTo(Duration.ofSeconds(1)) < 0);

            assertTrue(repository.findAttemptCountForActiveRequest(runTime, requestId).isEmpty());
            assertFalse(repository.scheduleRetry(
                    runTime, requestId, nextRetryAt.plusSeconds(60), "old"));

            UUID newRequestId = UUID.randomUUID();
            assertTrue(repository.claimRunForFetching(runTime, nextRetryAt.plusSeconds(1), newRequestId));
            assertEquals(newRequestId, findActiveRequestId(runTime));
            assertEquals(1, findAttemptCount(runTime));
            assertFalse(repository.scheduleRetry(
                    runTime, requestId, nextRetryAt.plusSeconds(60), "old-again"));
            assertEquals(newRequestId, findActiveRequestId(runTime));
        } finally {
            deleteRun(runTime);
        }
    }

    @Test
    void staleRecoveryCasRejectsStatusRequestAndUpdatedAtChanges() {
        Instant runTime = newRunTime();
        try {
            registerRun(runTime);
            UUID requestId = UUID.randomUUID();
            assertTrue(repository.claimRunForFetching(runTime, Instant.now(), requestId));

            Instant now = Instant.now();
            Instant staleBefore = now.minusSeconds(900);
            Instant oldUpdatedAt = now.minusSeconds(1200);
            Instant nextRetryAt = now.plusSeconds(60);
            setUpdatedAt(runTime, oldUpdatedAt);

            assertFalse(repository.recoverStaleFetchingRun(
                    runTime, UUID.randomUUID(), nextRetryAt, "wrong request", staleBefore));
            assertEquals("FETCHING", findStatus(runTime));
            assertEquals(requestId, findActiveRequestId(runTime));
            assertEquals(0, findAttemptCount(runTime));

            setStatus(runTime, "RETRY_WAIT");
            assertFalse(repository.recoverStaleFetchingRun(
                    runTime, requestId, nextRetryAt, "wrong status", staleBefore));
            assertEquals("RETRY_WAIT", findStatus(runTime));
            assertEquals(0, findAttemptCount(runTime));
            setStatus(runTime, "FETCHING");

            setUpdatedAt(runTime, now.minusSeconds(60));
            assertFalse(repository.recoverStaleFetchingRun(
                    runTime, requestId, nextRetryAt, "fresh update", staleBefore));
            assertEquals("FETCHING", findStatus(runTime));
            assertEquals(0, findAttemptCount(runTime));

            UUID replacementRequestId = UUID.randomUUID();
            setUpdatedAt(runTime, oldUpdatedAt);
            setActiveRequestId(runTime, replacementRequestId);
            assertFalse(repository.recoverStaleFetchingRun(
                    runTime, requestId, nextRetryAt, "wrong active request", staleBefore));
            assertEquals(replacementRequestId, findActiveRequestId(runTime));
            assertEquals(0, findAttemptCount(runTime));
        } finally {
            deleteRun(runTime);
        }
    }

    @Test
    void fifthFailedAttemptTransitionsToFailedWithoutSchedulingRetry() {
        Instant runTime = newRunTime();
        try {
            registerRun(runTime);
            UUID requestId = UUID.randomUUID();
            assertTrue(repository.claimRunForFetching(runTime, Instant.now(), requestId));
            assertTrue(repository.incrementPersistedProvinceCount(runTime));
            assertTrue(repository.incrementPersistedProvinceCount(runTime));
            setAttemptCount(runTime, 4);

            Instant now = Instant.now();
            Instant staleBefore = now.minusSeconds(900);
            setUpdatedAt(runTime, now.minusSeconds(1200));

            assertFalse(repository.scheduleRetry(
                    runTime, requestId, now.plusSeconds(60), "should-not-schedule"));
            assertEquals("FETCHING", findStatus(runTime));
            assertEquals(4, findAttemptCount(runTime));

            assertFalse(repository.failStaleFetchingRun(
                    runTime, UUID.randomUUID(), "wrong request", staleBefore));
            assertEquals("FETCHING", findStatus(runTime));
            assertEquals(4, findAttemptCount(runTime));

            assertTrue(repository.failStaleFetchingRun(
                    runTime, requestId, "exhausted", staleBefore));
            assertEquals("FAILED", findStatus(runTime));
            assertEquals(5, findAttemptCount(runTime));
            assertNull(findActiveRequestId(runTime));
            assertNull(findNextRetryAt(runTime));
            assertEquals("exhausted", findLastError(runTime));
            assertEquals(2, findPersistedProvinceCount(runTime));

            Instant later = now.plus(Duration.ofDays(1));
            assertFalse(repository.claimRunForFetching(runTime, later, UUID.randomUUID()));
            List<ReadyModelRun> readyRuns = repository.findRunsReadyForFetching(later, 1000);
            assertFalse(readyRuns.stream()
                    .anyMatch(run -> run.runInitialisationTime().equals(runTime)));
        } finally {
            deleteRun(runTime);
        }
    }

    @Test
    void normalFailurePathMarksFifthFailureFailedWithRequestCas() {
        Instant runTime = newRunTime();
        try {
            registerRun(runTime);
            UUID requestId = UUID.randomUUID();
            assertTrue(repository.claimRunForFetching(runTime, Instant.now(), requestId));
            assertTrue(repository.incrementPersistedProvinceCount(runTime));
            setAttemptCount(runTime, 4);

            assertFalse(repository.failExhaustedFetchingRun(
                    runTime, UUID.randomUUID(), "wrong request"));
            assertEquals("FETCHING", findStatus(runTime));
            assertEquals(4, findAttemptCount(runTime));
            assertEquals(requestId, findActiveRequestId(runTime));

            assertFalse(repository.scheduleRetry(
                    runTime, requestId, Instant.now().plusSeconds(60), "should-not-schedule"));
            assertTrue(repository.failExhaustedFetchingRun(runTime, requestId, "terminal"));
            assertEquals("FAILED", findStatus(runTime));
            assertEquals(5, findAttemptCount(runTime));
            assertNull(findActiveRequestId(runTime));
            assertNull(findNextRetryAt(runTime));
            assertEquals("terminal", findLastError(runTime));
            assertEquals(1, findPersistedProvinceCount(runTime));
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

    private OffsetDateTime findNextRetryAt(Instant runTime) {
        return jdbcTemplate.queryForObject(
                "SELECT next_retry_at FROM model_run_ingestion WHERE run_initialisation_time = :runTime",
                runParameters(runTime), OffsetDateTime.class);
    }

    private int findPersistedProvinceCount(Instant runTime) {
        return jdbcTemplate.queryForObject(
                "SELECT persisted_province_count::integer FROM model_run_ingestion WHERE run_initialisation_time = :runTime",
                runParameters(runTime), Integer.class);
    }

    private void setUpdatedAt(Instant runTime, Instant updatedAt) {
        jdbcTemplate.update(
                "UPDATE model_run_ingestion SET updated_at = :updatedAt WHERE run_initialisation_time = :runTime",
                runParameters(runTime).addValue("updatedAt", updatedAt.atOffset(ZoneOffset.UTC)));
    }

    private void setActiveRequestId(Instant runTime, UUID requestId) {
        if (requestId == null) {
            jdbcTemplate.update(
                    "UPDATE model_run_ingestion SET active_request_id = NULL WHERE run_initialisation_time = :runTime",
                    runParameters(runTime));
            return;
        }
        jdbcTemplate.update(
                "UPDATE model_run_ingestion SET active_request_id = :requestId WHERE run_initialisation_time = :runTime",
                runParameters(runTime).addValue("requestId", requestId));
    }

    private void setStatus(Instant runTime, String status) {
        jdbcTemplate.update(
                "UPDATE model_run_ingestion SET status = :status WHERE run_initialisation_time = :runTime",
                runParameters(runTime).addValue("status", status));
    }

    private void setAttemptCount(Instant runTime, int attemptCount) {
        jdbcTemplate.update(
                "UPDATE model_run_ingestion SET attempt_count = :attemptCount WHERE run_initialisation_time = :runTime",
                runParameters(runTime).addValue("attemptCount", attemptCount));
    }

    private void deleteRun(Instant runTime) {
        jdbcTemplate.update("DELETE FROM model_run_ingestion WHERE run_initialisation_time = :runTime",
                runParameters(runTime));
    }
}
