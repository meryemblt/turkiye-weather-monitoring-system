package com.example.weatherpersistence.repository;

import com.example.weatherpersistence.model.ModelRunStatus;
import com.example.weatherpersistence.model.ReadyModelRun;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.springframework.transaction.annotation.Transactional;
import java.sql.Types;

import java.util.List;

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
                                .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))
                                .addValue("availableAt", toDatabaseTimestamp(availableAt))
                                .addValue("safeToFetchAt", toDatabaseTimestamp(safeToFetchAt))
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

                OffsetDateTime latestRun = jdbcTemplate.queryForObject(
                                sql,
                                parameters,
                                (rs, rowNum) -> rs.getObject(1, OffsetDateTime.class));

                return Optional.ofNullable(latestRun)
                                .map(OffsetDateTime::toInstant);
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
                                .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))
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
                                .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))
                                .addValue("nextRetryAt", toDatabaseTimestamp(nextRetryAt))
                                .addValue("status", ModelRunStatus.RETRY_WAIT.name())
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
                                .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime));
                return jdbcTemplate.update(sql, parameters) == 1;
        }

        private OffsetDateTime toDatabaseTimestamp(Instant instant) {
                return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
        }

        @Transactional
        public boolean markProvincePersisted(
                        String modelName,
                        Instant runInitialisationTime,
                        int plateCode,
                        String provinceName) {

                if (modelName == null || modelName.isBlank() ||
                                runInitialisationTime == null ||
                                provinceName == null || provinceName.isBlank()) {

                        throw new IllegalArgumentException(
                                        "Model run and province information cannot be null or blank.");
                }

                if (plateCode < 1 || plateCode > 81) {
                        throw new IllegalArgumentException(
                                        "Plate code must be between 1 and 81.");
                }

                // 1. Register the province for this model run.
                String insertSql = """
                                INSERT INTO model_run_province_ingestion (
                                    model_name,
                                    run_initialisation_time,
                                    plate_code,
                                    province_name
                                )
                                VALUES (
                                    :modelName,
                                    :runInitialisationTime,
                                    :plateCode,
                                    :provinceName
                                )
                                ON CONFLICT (
                                    model_name,
                                    run_initialisation_time,
                                    plate_code
                                )
                                DO NOTHING
                                """;

                MapSqlParameterSource parameters = new MapSqlParameterSource()
                                .addValue("modelName", modelName)
                                .addValue("runInitialisationTime",
                                                toDatabaseTimestamp(runInitialisationTime))
                                .addValue("plateCode", plateCode, Types.SMALLINT)
                                .addValue("provinceName", provinceName);

                int inserted = jdbcTemplate.update(insertSql, parameters);

                // 2. Do not increment the counter for duplicate provinces.
                if (inserted == 0) {
                        return false;
                }

                // 3. Increment the persisted province count.
                String updateSql = """
                                UPDATE model_run_ingestion
                                SET persisted_province_count = persisted_province_count + 1,
                                    updated_at = CURRENT_TIMESTAMP
                                WHERE model_name = :modelName
                                  AND run_initialisation_time = :runInitialisationTime
                                  AND persisted_province_count < expected_province_count
                                """;

                int updated = jdbcTemplate.update(updateSql, parameters);

                // Roll back both operations if the counter cannot be updated.
                if (updated != 1) {
                        throw new IllegalStateException(
                                        "Could not update persisted province count for model run.");
                }

                return true;
        }

        public boolean markPersisted(
                        String modelName,
                        Instant runInitialisationTime) {

                if (modelName == null || modelName.isBlank()
                                || runInitialisationTime == null) {

                        throw new IllegalArgumentException(
                                        "Model name and run initialisation time cannot be null or blank.");
                }

                String sql = """
                                UPDATE model_run_ingestion AS run
                                SET status = :persistedStatus,
                                    persisted_at = CURRENT_TIMESTAMP,
                                    updated_at = CURRENT_TIMESTAMP,
                                    next_retry_at = NULL,
                                    last_error = NULL
                                WHERE run.model_name = :modelName
                                  AND run.run_initialisation_time = :runInitialisationTime
                                  AND run.status IN (:fetchingStatus, :retryWaitStatus)
                                  AND run.persisted_province_count = run.expected_province_count
                                  AND (
                                      SELECT COUNT(*)
                                      FROM model_run_province_ingestion AS province
                                      WHERE province.model_name = run.model_name
                                        AND province.run_initialisation_time =
                                            run.run_initialisation_time
                                  ) = run.expected_province_count
                                """;

                MapSqlParameterSource parameters = new MapSqlParameterSource()
                                .addValue("modelName", modelName)
                                .addValue(
                                                "runInitialisationTime",
                                                toDatabaseTimestamp(runInitialisationTime))
                                .addValue(
                                                "persistedStatus",
                                                ModelRunStatus.PERSISTED.name())
                                .addValue(
                                                "fetchingStatus",
                                                ModelRunStatus.FETCHING.name())
                                .addValue(
                                                "retryWaitStatus",
                                                ModelRunStatus.RETRY_WAIT.name());

                return jdbcTemplate.update(sql, parameters) == 1;
        }

        public boolean markWaitingForAvailability(
                        String modelName,
                        Instant runInitialisationTime) {

                String sql = """
                                UPDATE model_run_ingestion
                                SET status = :waitingStatus,
                                    updated_at = CURRENT_TIMESTAMP
                                WHERE model_name = :modelName
                                  AND run_initialisation_time = :runInitialisationTime
                                  AND status = :discoveredStatus
                                  AND safe_to_fetch_at > CURRENT_TIMESTAMP
                                """;

                MapSqlParameterSource parameters = new MapSqlParameterSource()
                                .addValue("modelName", modelName)
                                .addValue(
                                                "runInitialisationTime",
                                                toDatabaseTimestamp(runInitialisationTime))
                                .addValue(
                                                "waitingStatus",
                                                ModelRunStatus.WAITING_FOR_AVAILABILITY.name())
                                .addValue(
                                                "discoveredStatus",
                                                ModelRunStatus.DISCOVERED.name());

                return jdbcTemplate.update(sql, parameters) == 1;
        }

        public List<ReadyModelRun> findRunsReadyForFetching(
                        Instant now,
                        int limit) {

                if (now == null) {
                        throw new IllegalArgumentException(
                                        "Current time cannot be null.");
                }

                if (limit <= 0) {
                        throw new IllegalArgumentException(
                                        "Limit must be greater than zero.");
                }

                String sql = """
                                SELECT
                                    model_name,
                                    run_initialisation_time,
                                    available_at,
                                    safe_to_fetch_at,
                                    status,
                                    attempt_count
                                FROM model_run_ingestion
                                WHERE (
                                    (
                                        status IN (
                                            :discoveredStatus,
                                            :waitingStatus
                                        )
                                        AND safe_to_fetch_at <= :now
                                    )
                                    OR
                                    (
                                        status = :retryWaitStatus
                                        AND next_retry_at IS NOT NULL
                                        AND next_retry_at <= :now
                                    )
                                )
                                ORDER BY
                                    CASE
                                        WHEN status = :retryWaitStatus
                                        THEN next_retry_at
                                        ELSE safe_to_fetch_at
                                    END ASC,
                                    run_initialisation_time ASC
                                LIMIT :limit
                                """;

                MapSqlParameterSource parameters = new MapSqlParameterSource()
                                .addValue(
                                                "discoveredStatus",
                                                ModelRunStatus.DISCOVERED.name())
                                .addValue(
                                                "waitingStatus",
                                                ModelRunStatus.WAITING_FOR_AVAILABILITY.name())
                                .addValue(
                                                "retryWaitStatus",
                                                ModelRunStatus.RETRY_WAIT.name())
                                .addValue("now", toDatabaseTimestamp(now))
                                .addValue("limit", limit);

                return jdbcTemplate.query(
                                sql,
                                parameters,
                                (rs, rowNum) -> new ReadyModelRun(
                                                rs.getString("model_name"),
                                                rs.getObject(
                                                                "run_initialisation_time",
                                                                OffsetDateTime.class).toInstant(),
                                                rs.getObject(
                                                                "available_at",
                                                                OffsetDateTime.class).toInstant(),
                                                rs.getObject(
                                                                "safe_to_fetch_at",
                                                                OffsetDateTime.class).toInstant(),
                                                ModelRunStatus.valueOf(
                                                                rs.getString("status")),
                                                rs.getInt("attempt_count")));
        }

        public boolean claimRunForFetching(
                        String modelName,
                        Instant runInitialisationTime,
                        Instant now) {

                if (modelName == null || modelName.isBlank()
                                || runInitialisationTime == null
                                || now == null) {

                        throw new IllegalArgumentException(
                                        "Model run information and current time cannot be null.");
                }

                String sql = """
                                UPDATE model_run_ingestion
                                SET status = :fetchingStatus,
                                    next_retry_at = NULL,
                                    updated_at = CURRENT_TIMESTAMP
                                WHERE model_name = :modelName
                                  AND run_initialisation_time = :runInitialisationTime
                                  AND (
                                        (
                                            status IN (
                                                :discoveredStatus,
                                                :waitingStatus
                                            )
                                            AND safe_to_fetch_at <= :now
                                        )
                                        OR
                                        (
                                            status = :retryWaitStatus
                                            AND next_retry_at IS NOT NULL
                                            AND next_retry_at <= :now
                                        )
                                  )
                                """;

                MapSqlParameterSource parameters = new MapSqlParameterSource()
                                .addValue("modelName", modelName)
                                .addValue(
                                                "runInitialisationTime",
                                                toDatabaseTimestamp(runInitialisationTime))
                                .addValue("now", toDatabaseTimestamp(now))
                                .addValue(
                                                "fetchingStatus",
                                                ModelRunStatus.FETCHING.name())
                                .addValue(
                                                "discoveredStatus",
                                                ModelRunStatus.DISCOVERED.name())
                                .addValue(
                                                "waitingStatus",
                                                ModelRunStatus.WAITING_FOR_AVAILABILITY.name())
                                .addValue(
                                                "retryWaitStatus",
                                                ModelRunStatus.RETRY_WAIT.name());

                return jdbcTemplate.update(sql, parameters) == 1;
        }

        public boolean markFailed(
                        String modelName,
                        Instant runInitialisationTime,
                        String errorMessage) {

                if (modelName == null || modelName.isBlank()
                                || runInitialisationTime == null
                                || errorMessage == null || errorMessage.isBlank()) {

                        throw new IllegalArgumentException(
                                        "Model run information and error message cannot be null or blank.");
                }

                String sql = """
                                UPDATE model_run_ingestion
                                SET status = :failedStatus,
                                    next_retry_at = NULL,
                                    last_error = :errorMessage,
                                    updated_at = CURRENT_TIMESTAMP
                                WHERE model_name = :modelName
                                  AND run_initialisation_time = :runInitialisationTime
                                  AND status IN (
                                        :discoveredStatus,
                                        :waitingStatus,
                                        :fetchingStatus,
                                        :retryWaitStatus
                                  )
                                """;

                MapSqlParameterSource parameters = new MapSqlParameterSource()
                                .addValue("modelName", modelName)
                                .addValue(
                                                "runInitialisationTime",
                                                toDatabaseTimestamp(runInitialisationTime))
                                .addValue(
                                                "failedStatus",
                                                ModelRunStatus.FAILED.name())
                                .addValue(
                                                "discoveredStatus",
                                                ModelRunStatus.DISCOVERED.name())
                                .addValue(
                                                "waitingStatus",
                                                ModelRunStatus.WAITING_FOR_AVAILABILITY.name())
                                .addValue(
                                                "fetchingStatus",
                                                ModelRunStatus.FETCHING.name())
                                .addValue(
                                                "retryWaitStatus",
                                                ModelRunStatus.RETRY_WAIT.name())
                                .addValue("errorMessage", errorMessage);

                return jdbcTemplate.update(sql, parameters) == 1;
        }

}
