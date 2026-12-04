
package com.example.weatherpersistence.repository;

import com.example.weatherpersistence.model.ModelRunStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

@Repository
public class ModelRunIngestionRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public ModelRunIngestionRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean registerRun(
            String modelName,
            Instant runInitialisationTime,
            Instant availableAt,
            Instant safeToFetchAt) {

        String sql = """
                INSERT INTO model_run_ingestion (
                    model_name,
                    run_initialisation_time,
                    available_at,
                    safe_to_fetch_at,
                    status
                )
                VALUES (
                    :modelName,
                    :runInitialisationTime,
                    :availableAt,
                    :safeToFetchAt,
                    :status
                )
                ON CONFLICT (model_name, run_initialisation_time)
                DO NOTHING
                """;

        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("modelName", modelName)
                .addValue("runInitialisationTime", runInitialisationTime)
                .addValue("availableAt", availableAt)
                .addValue("safeToFetchAt", safeToFetchAt)
                .addValue("status", ModelRunStatus.DISCOVERED.name());

        return jdbcTemplate.update(sql, parameters) == 1;
    }

    public Optional<Instant> findLatestPersistedRun(String modelName) {

        String sql = """
                SELECT MAX(run_initialisation_time)
                FROM model_run_ingestion
                WHERE model_name = :modelName
                  AND status = :status
                """;

        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("modelName", modelName)
                .addValue("status", ModelRunStatus.PERSISTED.name());

        Instant latestRun = jdbcTemplate.queryForObject(
                sql,
                parameters,
                Instant.class);

        return Optional.ofNullable(latestRun);
    }

    public boolean updateStatus(String modelName, Instant runInitialisationTime, ModelRunStatus status) {

        String sql = """
                UPDATE model_run_ingestion
                SET status = :status,
                    updated_at = CURRENT_TIMESTAMP
                WHERE model_name = :modelName
                  AND run_initialisation_time = :runInitialisationTime
                """;

        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("modelName", modelName)
                .addValue("runInitialisationTime", runInitialisationTime)
                .addValue("status", status.name());

        return jdbcTemplate.update(sql, parameters) == 1;
    }

    public boolean scheduleRetry(
            String modelName,
            Instant runInitialisationTime,
            Instant nextRetryAt,
            String errorMessage) {

        String sql = """
                UPDATE model_run_ingestion
                SET status = :status,
                    attempt_count = attempt_count + 1,
                    next_retry_at = :nextRetryAt,
                    last_error = :errorMessage,
                    updated_at = CURRENT_TIMESTAMP
                WHERE model_name = :modelName
                  AND run_initialisation_time = :runInitialisationTime
                """;

        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("modelName", modelName)
                .addValue("runInitialisationTime", runInitialisationTime)
                .addValue("status", ModelRunStatus.RETRY_WAIT.name())
                .addValue("nextRetryAt", nextRetryAt)
                .addValue("errorMessage", errorMessage);

        return jdbcTemplate.update(sql, parameters) == 1;
    }

    public boolean incrementAttemptCount(
            String modelName,
            Instant runInitialisationTime) {

        String sql = """
                UPDATE model_run_ingestion
                SET attempt_count = attempt_count + 1,
                    updated_at = CURRENT_TIMESTAMP
                WHERE model_name = :modelName
                  AND run_initialisation_time = :runInitialisationTime
                """;

        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("modelName", modelName)
                .addValue("runInitialisationTime", runInitialisationTime);

        return jdbcTemplate.update(sql, parameters) == 1;
    }

}
