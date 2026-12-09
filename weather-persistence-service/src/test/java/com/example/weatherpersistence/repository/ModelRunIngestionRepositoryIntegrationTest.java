
package com.example.weatherpersistence.repository;

import com.example.weatherpersistence.model.ModelRunStatus;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

import com.example.weatherpersistence.model.ReadyModelRun;
import java.util.List;
import java.util.Set;

@SpringBootTest
class ModelRunIngestionRepositoryIntegrationTest {

    @Autowired
    private ModelRunIngestionRepository repository;

    @Autowired
    private NamedParameterJdbcTemplate jdbcTemplate;

    @Test
    void marksProvincePersistedAndIgnoresDuplicateProvince() {

        TestRun run = createRun();

        try {
            // First insertion: Ankara
            assertTrue(
                    repository.markProvincePersisted(
                            run.modelName(),
                            run.runInitialisationTime(),
                            6,
                            "Ankara"));

            // Duplicate insertion: Ankara again
            assertFalse(
                    repository.markProvincePersisted(
                            run.modelName(),
                            run.runInitialisationTime(),
                            6,
                            "Ankara"));

            // Province must be stored only once.
            assertEquals(1, countProvinceRows(run));

            // Counter must also be incremented only once.
            assertEquals(1, findPersistedProvinceCount(run));

        } finally {
            deleteRun(run);
        }
    }

    @Test
    void rejectsInvalidPlateCode() {

        TestRun run = createRun();

        try {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> repository.markProvincePersisted(
                            run.modelName(),
                            run.runInitialisationTime(),
                            82,
                            "Invalid Province"));

            assertEquals(0, countProvinceRows(run));
            assertEquals(0, findPersistedProvinceCount(run));

        } finally {
            deleteRun(run);
        }
    }

    @Test
    void rollsBackProvinceInsertionWhenCounterCannotBeUpdated() {

        TestRun run = createRun();

        try {
            // Simulate a run whose province counter is already full.
            jdbcTemplate.update(
                    """
                            UPDATE model_run_ingestion
                            SET persisted_province_count = expected_province_count
                            WHERE model_name = :modelName
                              AND run_initialisation_time = :runInitialisationTime
                            """,
                    runParameters(run));

            // Province insertion succeeds initially,
            // but the counter update must fail.
            assertThrows(
                    IllegalStateException.class,
                    () -> repository.markProvincePersisted(
                            run.modelName(),
                            run.runInitialisationTime(),
                            6,
                            "Ankara"));

            // The province insertion must have been rolled back.
            assertEquals(0, countProvinceRows(run));

            // The original counter value must remain unchanged.
            assertEquals(81, findPersistedProvinceCount(run));

        } finally {
            deleteRun(run);
        }
    }

    private TestRun createRun() {

        String modelName = "test-" + UUID.randomUUID();

        Instant runTime = Instant.now()
                .truncatedTo(ChronoUnit.MICROS);

        boolean registered = repository.registerRun(
                modelName,
                runTime,
                runTime.plusSeconds(60),
                runTime.plusSeconds(660));

        assertTrue(registered);

        return new TestRun(modelName, runTime);
    }

    private long countProvinceRows(TestRun run) {

        Long count = jdbcTemplate.queryForObject(
                """
                        SELECT COUNT(*)
                        FROM model_run_province_ingestion
                        WHERE model_name = :modelName
                          AND run_initialisation_time = :runInitialisationTime
                        """,
                runParameters(run),
                Long.class);

        return count;
    }

    private int findPersistedProvinceCount(TestRun run) {

        Integer count = jdbcTemplate.queryForObject(
                """
                        SELECT persisted_province_count::integer
                        FROM model_run_ingestion
                        WHERE model_name = :modelName
                          AND run_initialisation_time = :runInitialisationTime
                        """,
                runParameters(run),
                Integer.class);

        return count;
    }

    private MapSqlParameterSource runParameters(TestRun run) {

        return new MapSqlParameterSource()
                .addValue("modelName", run.modelName())
                .addValue(
                        "runInitialisationTime",
                        run.runInitialisationTime()
                                .atOffset(ZoneOffset.UTC));
    }

    private void deleteRun(TestRun run) {

        jdbcTemplate.update(
                """
                        DELETE FROM model_run_ingestion
                        WHERE model_name = :modelName
                          AND run_initialisation_time = :runInitialisationTime
                        """,
                runParameters(run));
    }

    private record TestRun(
            String modelName,
            Instant runInitialisationTime) {
    }

    @Test
    void marksRunWaitingForAvailability() {

        TestRun run = createRunWithSafeTime(
                Instant.now().plusSeconds(3600));

        try {
            assertTrue(
                    repository.markWaitingForAvailability(
                            run.modelName(),
                            run.runInitialisationTime()));

            assertEquals(
                    ModelRunStatus.WAITING_FOR_AVAILABILITY.name(),
                    findStatus(run));

            // It must not transition a second time.
            assertFalse(
                    repository.markWaitingForAvailability(
                            run.modelName(),
                            run.runInitialisationTime()));

        } finally {
            deleteRun(run);
        }
    }

    @Test
    void findsOnlyRunsReadyForFetching() {

        Instant now = Instant.now();

        TestRun discoveredRun = createRunWithSafeTime(now.minusSeconds(60));

        TestRun waitingRun = createRunWithSafeTime(now.minusSeconds(60));

        TestRun retryReadyRun = createRunWithSafeTime(now.minusSeconds(60));

        TestRun waitingFutureRun = createRunWithSafeTime(now.plusSeconds(3600));

        TestRun retryFutureRun = createRunWithSafeTime(now.minusSeconds(60));

        TestRun fetchingRun = createRunWithSafeTime(now.minusSeconds(60));

        try {
            repository.updateStatus(
                    waitingRun.modelName(),
                    waitingRun.runInitialisationTime(),
                    ModelRunStatus.WAITING_FOR_AVAILABILITY);

            repository.scheduleRetry(
                    retryReadyRun.modelName(),
                    retryReadyRun.runInitialisationTime(),
                    now.minusSeconds(30),
                    "Temporary API error");

            repository.updateStatus(
                    waitingFutureRun.modelName(),
                    waitingFutureRun.runInitialisationTime(),
                    ModelRunStatus.WAITING_FOR_AVAILABILITY);

            repository.scheduleRetry(
                    retryFutureRun.modelName(),
                    retryFutureRun.runInitialisationTime(),
                    now.plusSeconds(3600),
                    "Temporary API error");

            assertTrue(
                    repository.claimRunForFetching(
                            fetchingRun.modelName(),
                            fetchingRun.runInitialisationTime(),
                            now));

            List<ReadyModelRun> readyRuns = repository.findRunsReadyForFetching(now, 10);

            Set<String> testModelNames = Set.of(
                    discoveredRun.modelName(),
                    waitingRun.modelName(),
                    retryReadyRun.modelName(),
                    waitingFutureRun.modelName(),
                    retryFutureRun.modelName(),
                    fetchingRun.modelName());

            List<ReadyModelRun> testReadyRuns = readyRuns.stream()
                    .filter(run -> testModelNames.contains(run.modelName()))
                    .toList();

            assertEquals(3, testReadyRuns.size());

            assertTrue(containsRun(testReadyRuns, discoveredRun));
            assertTrue(containsRun(testReadyRuns, waitingRun));
            assertTrue(containsRun(testReadyRuns, retryReadyRun));

            assertFalse(containsRun(testReadyRuns, waitingFutureRun));
            assertFalse(containsRun(testReadyRuns, retryFutureRun));
            assertFalse(containsRun(testReadyRuns, fetchingRun));

            assertTrue(containsRun(readyRuns, discoveredRun));
            assertTrue(containsRun(readyRuns, waitingRun));
            assertTrue(containsRun(readyRuns, retryReadyRun));

            assertFalse(containsRun(readyRuns, waitingFutureRun));
            assertFalse(containsRun(readyRuns, retryFutureRun));
            assertFalse(containsRun(readyRuns, fetchingRun));

        } finally {
            deleteRun(discoveredRun);
            deleteRun(waitingRun);
            deleteRun(retryReadyRun);
            deleteRun(waitingFutureRun);
            deleteRun(retryFutureRun);
            deleteRun(fetchingRun);
        }
    }

    @Test
    void claimsReadyRunOnlyOnce() {

        Instant now = Instant.now();

        TestRun run = createRunWithSafeTime(
                now.minusSeconds(60));

        try {
            assertTrue(
                    repository.claimRunForFetching(
                            run.modelName(),
                            run.runInitialisationTime(),
                            now));

            assertEquals(
                    ModelRunStatus.FETCHING.name(),
                    findStatus(run));

            // Another worker must not claim the same run.
            assertFalse(
                    repository.claimRunForFetching(
                            run.modelName(),
                            run.runInitialisationTime(),
                            now));

        } finally {
            deleteRun(run);
        }
    }

    @Test
    void marksRetryWaitingRunAsFailed() {

        TestRun run = createRunWithSafeTime(
                Instant.now().minusSeconds(60));

        try {
            repository.scheduleRetry(
                    run.modelName(),
                    run.runInitialisationTime(),
                    Instant.now().plusSeconds(3600),
                    "Maximum retry test");

            assertTrue(
                    repository.markFailed(
                            run.modelName(),
                            run.runInitialisationTime(),
                            "Maximum retry attempts exceeded."));

            assertEquals(
                    ModelRunStatus.FAILED.name(),
                    findStatus(run));

            assertTrue(isNextRetryAtNull(run));

            assertEquals(
                    "Maximum retry attempts exceeded.",
                    findLastError(run));

            // FAILED must not be updated again.
            assertFalse(
                    repository.markFailed(
                            run.modelName(),
                            run.runInitialisationTime(),
                            "Another error"));

        } finally {
            deleteRun(run);
        }
    }

    @Test
    void marksRunPersistedOnlyWhenAllProvincesAreSaved() {

        TestRun run = createRunWithSafeTime(
                Instant.now().minusSeconds(60));

        try {
            assertTrue(
                    repository.claimRunForFetching(
                            run.modelName(),
                            run.runInitialisationTime(),
                            Instant.now()));

            // Save all 81 provinces.
            for (int plateCode = 1; plateCode <= 81; plateCode++) {

                assertTrue(
                        repository.markProvincePersisted(
                                run.modelName(),
                                run.runInitialisationTime(),
                                plateCode,
                                "Province-" + plateCode));
            }

            assertEquals(81, findPersistedProvinceCount(run));

            assertTrue(
                    repository.markPersisted(
                            run.modelName(),
                            run.runInitialisationTime()));

            assertEquals(
                    ModelRunStatus.PERSISTED.name(),
                    findStatus(run));

            assertTrue(hasPersistedAt(run));

            // A completed run cannot be completed again.
            assertFalse(
                    repository.markPersisted(
                            run.modelName(),
                            run.runInitialisationTime()));

        } finally {
            deleteRun(run);
        }
    }

    private TestRun createRunWithSafeTime(Instant safeToFetchAt) {

        String modelName = "test-" + UUID.randomUUID();

        Instant runTime = Instant.now()
                .minusSeconds(7200)
                .truncatedTo(ChronoUnit.MICROS);

        Instant availableAt = runTime.plusSeconds(600);

        assertTrue(safeToFetchAt.isAfter(availableAt));

        assertTrue(
                repository.registerRun(
                        modelName,
                        runTime,
                        availableAt,
                        safeToFetchAt));

        return new TestRun(modelName, runTime);
    }

    private String findStatus(TestRun run) {

        return jdbcTemplate.queryForObject(
                """
                        SELECT status
                        FROM model_run_ingestion
                        WHERE model_name = :modelName
                          AND run_initialisation_time = :runInitialisationTime
                        """,
                runParameters(run),
                String.class);
    }

    private boolean containsRun(
            List<ReadyModelRun> runs,
            TestRun run) {

        return runs.stream().anyMatch(candidate -> candidate.modelName().equals(run.modelName())
                && candidate.runInitialisationTime()
                        .equals(run.runInitialisationTime()));
    }

    private boolean isNextRetryAtNull(TestRun run) {

        return Boolean.TRUE.equals(
                jdbcTemplate.queryForObject(
                        """
                                SELECT next_retry_at IS NULL
                                FROM model_run_ingestion
                                WHERE model_name = :modelName
                                  AND run_initialisation_time = :runInitialisationTime
                                """,
                        runParameters(run),
                        Boolean.class));
    }

    private String findLastError(TestRun run) {

        return jdbcTemplate.queryForObject(
                """
                        SELECT last_error
                        FROM model_run_ingestion
                        WHERE model_name = :modelName
                          AND run_initialisation_time = :runInitialisationTime
                        """,
                runParameters(run),
                String.class);
    }

    private boolean hasPersistedAt(TestRun run) {

        return Boolean.TRUE.equals(
                jdbcTemplate.queryForObject(
                        """
                                SELECT persisted_at IS NOT NULL
                                FROM model_run_ingestion
                                WHERE model_name = :modelName
                                  AND run_initialisation_time = :runInitialisationTime
                                """,
                        runParameters(run),
                        Boolean.class));
    }
}
