
package com.example.weatherpersistence.service;

import com.example.weatherpersistence.dto.ModelRunDiscoveredEvent;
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

@SpringBootTest
class ModelRunIngestionServiceIntegrationTest {

    @Autowired
    private ModelRunIngestionService ingestionService;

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
                "test-" + UUID.randomUUID(),
                runTime,
                availableAt,
                safeToFetchAt);
    }

    private String findStatus(ModelRunDiscoveredEvent event) {

        return jdbcTemplate.queryForObject(
                """
                        SELECT status
                        FROM model_run_ingestion
                        WHERE model_name = :modelName
                          AND run_initialisation_time = :runInitialisationTime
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
                        WHERE model_name = :modelName
                          AND run_initialisation_time = :runInitialisationTime
                        """,
                parameters(event),
                Integer.class);
    }

    private long countRuns(ModelRunDiscoveredEvent event) {

        return jdbcTemplate.queryForObject(
                """
                        SELECT COUNT(*)
                        FROM model_run_ingestion
                        WHERE model_name = :modelName
                          AND run_initialisation_time = :runInitialisationTime
                        """,
                parameters(event),
                Long.class);
    }

    private MapSqlParameterSource parameters(
            ModelRunDiscoveredEvent event) {

        return new MapSqlParameterSource()
                .addValue("modelName", event.modelName())
                .addValue(
                        "runInitialisationTime",
                        event.runInitialisationTime()
                                .atOffset(ZoneOffset.UTC));
    }

    private void deleteRun(ModelRunDiscoveredEvent event) {

        jdbcTemplate.update(
                """
                        DELETE FROM model_run_ingestion
                        WHERE model_name = :modelName
                          AND run_initialisation_time = :runInitialisationTime
                        """,
                parameters(event));
    }
}
