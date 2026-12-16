package com.example.weatherpersistence.repository;

import com.example.weatherpersistence.model.ModelRunStatus;
import com.example.weatherpersistence.model.ReadyModelRun;
import com.example.weatherpersistence.model.StaleFetchingRun;
import com.example.weatherpersistence.service.ModelRunRetryPolicy;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

@Repository
public class ModelRunIngestionRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public ModelRunIngestionRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean registerRun(
            Instant runInitialisationTime,
            Instant availableAt,
            Instant safeToFetchAt) {

        String sql = """
                INSERT INTO model_run_ingestion (
                    run_initialisation_time, available_at, safe_to_fetch_at, status
                )
                VALUES (:runInitialisationTime, :availableAt, :safeToFetchAt, :status)
                ON CONFLICT (run_initialisation_time) DO NOTHING
                """;

        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))
                .addValue("availableAt", toDatabaseTimestamp(availableAt))
                .addValue("safeToFetchAt", toDatabaseTimestamp(safeToFetchAt))
                .addValue("status", ModelRunStatus.DISCOVERED.name());
        return jdbcTemplate.update(sql, parameters) == 1;
    }

    public Optional<Instant> findLatestPersistedRun() {
        String sql = """
                SELECT MAX(run_initialisation_time)
                FROM model_run_ingestion
                WHERE status = :status
                """;
        OffsetDateTime latestRun = jdbcTemplate.queryForObject(
                sql,
                new MapSqlParameterSource("status", ModelRunStatus.PERSISTED.name()),
                (rs, rowNum) -> rs.getObject(1, OffsetDateTime.class));
        return Optional.ofNullable(latestRun).map(OffsetDateTime::toInstant);
    }

    public boolean updateStatus(Instant runInitialisationTime, ModelRunStatus status) {
        String sql = """
                UPDATE model_run_ingestion
                SET status = :status,
                    active_request_id = CASE WHEN :status = :failedStatus THEN NULL ELSE active_request_id END,
                    updated_at = CURRENT_TIMESTAMP
                WHERE run_initialisation_time = :runInitialisationTime
                """;
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))
                .addValue("status", status.name())
                .addValue("failedStatus", ModelRunStatus.FAILED.name());
        return jdbcTemplate.update(sql, parameters) == 1;
    }

    public boolean scheduleRetry(
            Instant runInitialisationTime,
            UUID requestId,
            Instant nextRetryAt,
            String errorMessage) {
        if (runInitialisationTime == null || requestId == null || nextRetryAt == null
                || errorMessage == null || errorMessage.isBlank()) {
            throw new IllegalArgumentException("Run, request ID, retry time, and error message are required.");
        }

        String sql = """
                UPDATE model_run_ingestion
                SET status = :status,
                    attempt_count = attempt_count + 1,
                    next_retry_at = :nextRetryAt,
                    last_error = :errorMessage,
                    active_request_id = NULL,
                    updated_at = CURRENT_TIMESTAMP
                WHERE run_initialisation_time = :runInitialisationTime
                  AND status = :fetchingStatus
                  AND active_request_id = :requestId
                  AND attempt_count < :maxAttemptsBeforeFailure
                """;
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))
                .addValue("requestId", requestId)
                .addValue("nextRetryAt", toDatabaseTimestamp(nextRetryAt))
                .addValue("fetchingStatus", ModelRunStatus.FETCHING.name())
                .addValue("status", ModelRunStatus.RETRY_WAIT.name())
                .addValue("errorMessage", errorMessage)
                .addValue("maxAttemptsBeforeFailure", ModelRunRetryPolicy.MAX_FAILED_ATTEMPTS - 1);
        return jdbcTemplate.update(sql, parameters) == 1;
    }

    public OptionalInt findAttemptCountForActiveRequest(Instant runInitialisationTime, UUID requestId) {
        if (runInitialisationTime == null || requestId == null) {
            throw new IllegalArgumentException("Run initialisation time and request ID cannot be null.");
        }
        String sql = """
                SELECT attempt_count
                FROM model_run_ingestion
                WHERE run_initialisation_time = :runInitialisationTime
                  AND status = :fetchingStatus
                  AND active_request_id = :requestId
                """;
        List<Integer> counts = jdbcTemplate.query(sql, new MapSqlParameterSource()
                        .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))
                        .addValue("fetchingStatus", ModelRunStatus.FETCHING.name())
                        .addValue("requestId", requestId),
                (rs, rowNum) -> rs.getInt("attempt_count"));
        return counts.isEmpty() ? OptionalInt.empty() : OptionalInt.of(counts.get(0));
    }

    public boolean lockActiveFetchRequest(Instant runInitialisationTime, UUID requestId) {
        if (runInitialisationTime == null || requestId == null) {
            throw new IllegalArgumentException("Run initialisation time and request ID cannot be null.");
        }
        String sql = """
                SELECT run_initialisation_time
                FROM model_run_ingestion
                WHERE run_initialisation_time = :runInitialisationTime
                  AND status = :fetchingStatus
                  AND active_request_id = :requestId
                FOR UPDATE
                """;
        List<Instant> matches = jdbcTemplate.query(sql, new MapSqlParameterSource()
                        .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))
                        .addValue("fetchingStatus", ModelRunStatus.FETCHING.name())
                        .addValue("requestId", requestId),
                (rs, rowNum) -> rs.getObject("run_initialisation_time", OffsetDateTime.class).toInstant());
        return !matches.isEmpty();
    }

    public boolean incrementAttemptCount(Instant runInitialisationTime) {
        String sql = """
                UPDATE model_run_ingestion
                SET attempt_count = attempt_count + 1, updated_at = CURRENT_TIMESTAMP
                WHERE run_initialisation_time = :runInitialisationTime
                """;
        return jdbcTemplate.update(sql, new MapSqlParameterSource()
                .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))) == 1;
    }

    public boolean incrementPersistedProvinceCount(Instant runInitialisationTime) {
        String sql = """
                UPDATE model_run_ingestion
                SET persisted_province_count = persisted_province_count + 1,
                    updated_at = CURRENT_TIMESTAMP
                WHERE run_initialisation_time = :runInitialisationTime
                  AND status IN (:fetchingStatus, :retryWaitStatus)
                  AND persisted_province_count < expected_province_count
                """;
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))
                .addValue("fetchingStatus", ModelRunStatus.FETCHING.name())
                .addValue("retryWaitStatus", ModelRunStatus.RETRY_WAIT.name());
        return jdbcTemplate.update(sql, parameters) == 1;
    }

    private OffsetDateTime toDatabaseTimestamp(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    public boolean markPersisted(Instant runInitialisationTime) {
        if (runInitialisationTime == null) {
            throw new IllegalArgumentException("Run initialisation time cannot be null.");
        }

        String sql = """
                UPDATE model_run_ingestion
                SET status = :persistedStatus,
                    persisted_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP,
                    next_retry_at = NULL,
                    last_error = NULL,
                    active_request_id = NULL
                WHERE run_initialisation_time = :runInitialisationTime
                  AND status IN (:fetchingStatus, :retryWaitStatus)
                  AND persisted_province_count = expected_province_count
                """;
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))
                .addValue("persistedStatus", ModelRunStatus.PERSISTED.name())
                .addValue("fetchingStatus", ModelRunStatus.FETCHING.name())
                .addValue("retryWaitStatus", ModelRunStatus.RETRY_WAIT.name());
        return jdbcTemplate.update(sql, parameters) == 1;
    }

    public boolean markWaitingForAvailability(Instant runInitialisationTime) {
        String sql = """
                UPDATE model_run_ingestion
                SET status = :waitingStatus, updated_at = CURRENT_TIMESTAMP
                WHERE run_initialisation_time = :runInitialisationTime
                  AND status = :discoveredStatus
                  AND safe_to_fetch_at > CURRENT_TIMESTAMP
                """;
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))
                .addValue("waitingStatus", ModelRunStatus.WAITING_FOR_AVAILABILITY.name())
                .addValue("discoveredStatus", ModelRunStatus.DISCOVERED.name());
        return jdbcTemplate.update(sql, parameters) == 1;
    }

    public List<ReadyModelRun> findRunsReadyForFetching(Instant now, int limit) {
        if (now == null) {
            throw new IllegalArgumentException("Current time cannot be null.");
        }
        if (limit <= 0) {
            throw new IllegalArgumentException("Limit must be greater than zero.");
        }

        String sql = """
                SELECT run_initialisation_time, available_at, safe_to_fetch_at, status, attempt_count
                FROM model_run_ingestion
                WHERE (
                    (status IN (:discoveredStatus, :waitingStatus) AND safe_to_fetch_at <= :now)
                    OR
                    (status = :retryWaitStatus AND next_retry_at IS NOT NULL AND next_retry_at <= :now)
                )
                ORDER BY
                    CASE WHEN status = :retryWaitStatus THEN next_retry_at ELSE safe_to_fetch_at END ASC,
                    run_initialisation_time ASC
                LIMIT :limit
                """;
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("discoveredStatus", ModelRunStatus.DISCOVERED.name())
                .addValue("waitingStatus", ModelRunStatus.WAITING_FOR_AVAILABILITY.name())
                .addValue("retryWaitStatus", ModelRunStatus.RETRY_WAIT.name())
                .addValue("now", toDatabaseTimestamp(now))
                .addValue("limit", limit);
        return jdbcTemplate.query(sql, parameters, (rs, rowNum) -> new ReadyModelRun(
                rs.getObject("run_initialisation_time", OffsetDateTime.class).toInstant(),
                rs.getObject("available_at", OffsetDateTime.class).toInstant(),
                rs.getObject("safe_to_fetch_at", OffsetDateTime.class).toInstant(),
                ModelRunStatus.valueOf(rs.getString("status")),
                rs.getInt("attempt_count")));
    }

    public boolean claimRunForFetching(Instant runInitialisationTime, Instant now, UUID requestId) {
        if (runInitialisationTime == null || now == null || requestId == null) {
            throw new IllegalArgumentException("Run, current time, and request ID cannot be null.");
        }

        String sql = """
                UPDATE model_run_ingestion
                SET status = :fetchingStatus, next_retry_at = NULL, active_request_id = :requestId,
                    updated_at = CURRENT_TIMESTAMP
                WHERE run_initialisation_time = :runInitialisationTime
                  AND (
                      (status IN (:discoveredStatus, :waitingStatus) AND safe_to_fetch_at <= :now)
                      OR
                      (status = :retryWaitStatus AND next_retry_at IS NOT NULL AND next_retry_at <= :now)
                  )
                """;
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))
                .addValue("requestId", requestId)
                .addValue("now", toDatabaseTimestamp(now))
                .addValue("fetchingStatus", ModelRunStatus.FETCHING.name())
                .addValue("discoveredStatus", ModelRunStatus.DISCOVERED.name())
                .addValue("waitingStatus", ModelRunStatus.WAITING_FOR_AVAILABILITY.name())
                .addValue("retryWaitStatus", ModelRunStatus.RETRY_WAIT.name());
        return jdbcTemplate.update(sql, parameters) == 1;
    }

    public List<StaleFetchingRun> findStaleFetchingRuns(Instant staleBefore, int limit) {
        if (staleBefore == null) {
            throw new IllegalArgumentException("Stale cutoff cannot be null.");
        }
        if (limit <= 0) {
            throw new IllegalArgumentException("Limit must be greater than zero.");
        }

        String sql = """
                SELECT run_initialisation_time, active_request_id, attempt_count,
                       persisted_province_count, expected_province_count
                FROM model_run_ingestion
                WHERE status = :fetchingStatus
                  AND updated_at < :staleBefore
                ORDER BY
                    CASE WHEN active_request_id IS NULL THEN 1 ELSE 0 END ASC,
                    updated_at ASC,
                    run_initialisation_time ASC
                LIMIT :limit
                """;
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("fetchingStatus", ModelRunStatus.FETCHING.name())
                .addValue("staleBefore", toDatabaseTimestamp(staleBefore))
                .addValue("limit", limit);
        return jdbcTemplate.query(sql, parameters, (rs, rowNum) -> new StaleFetchingRun(
                rs.getObject("run_initialisation_time", OffsetDateTime.class).toInstant(),
                rs.getObject("active_request_id", UUID.class),
                rs.getInt("attempt_count"),
                rs.getInt("persisted_province_count"),
                rs.getInt("expected_province_count")));
    }

    public boolean recoverStaleFetchingRun(
            Instant runInitialisationTime,
            UUID requestId,
            Instant nextRetryAt,
            String errorMessage,
            Instant staleBefore) {
        if (runInitialisationTime == null || requestId == null || nextRetryAt == null
                || errorMessage == null || errorMessage.isBlank() || staleBefore == null) {
            throw new IllegalArgumentException(
                    "Run, request ID, retry time, error message, and stale cutoff are required.");
        }

        String sql = """
                UPDATE model_run_ingestion
                SET status = :retryWaitStatus,
                    attempt_count = attempt_count + 1,
                    next_retry_at = :nextRetryAt,
                    last_error = :errorMessage,
                    active_request_id = NULL,
                    updated_at = CURRENT_TIMESTAMP
                WHERE run_initialisation_time = :runInitialisationTime
                  AND status = :fetchingStatus
                  AND active_request_id = :requestId
                  AND updated_at < :staleBefore
                  AND persisted_province_count < expected_province_count
                  AND attempt_count < :maxAttemptsBeforeFailure
                """;
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))
                .addValue("requestId", requestId)
                .addValue("nextRetryAt", toDatabaseTimestamp(nextRetryAt))
                .addValue("errorMessage", errorMessage)
                .addValue("staleBefore", toDatabaseTimestamp(staleBefore))
                .addValue("fetchingStatus", ModelRunStatus.FETCHING.name())
                .addValue("retryWaitStatus", ModelRunStatus.RETRY_WAIT.name())
                .addValue("maxAttemptsBeforeFailure", ModelRunRetryPolicy.MAX_FAILED_ATTEMPTS - 1);
        return jdbcTemplate.update(sql, parameters) == 1;
    }

    public boolean failStaleFetchingRun(
            Instant runInitialisationTime,
            UUID requestId,
            String errorMessage,
            Instant staleBefore) {
        if (runInitialisationTime == null || requestId == null
                || errorMessage == null || errorMessage.isBlank() || staleBefore == null) {
            throw new IllegalArgumentException(
                    "Run, request ID, error message, and stale cutoff are required.");
        }

        String sql = """
                UPDATE model_run_ingestion
                SET status = :failedStatus,
                    attempt_count = attempt_count + 1,
                    next_retry_at = NULL,
                    last_error = :errorMessage,
                    active_request_id = NULL,
                    updated_at = CURRENT_TIMESTAMP
                WHERE run_initialisation_time = :runInitialisationTime
                  AND status = :fetchingStatus
                  AND active_request_id = :requestId
                  AND updated_at < :staleBefore
                  AND persisted_province_count < expected_province_count
                  AND attempt_count >= :maxAttemptsBeforeFailure
                """;
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))
                .addValue("requestId", requestId)
                .addValue("errorMessage", errorMessage)
                .addValue("staleBefore", toDatabaseTimestamp(staleBefore))
                .addValue("fetchingStatus", ModelRunStatus.FETCHING.name())
                .addValue("failedStatus", ModelRunStatus.FAILED.name())
                .addValue("maxAttemptsBeforeFailure", ModelRunRetryPolicy.MAX_FAILED_ATTEMPTS - 1);
        return jdbcTemplate.update(sql, parameters) == 1;
    }

    public boolean finalizeStaleFetchingRun(
            Instant runInitialisationTime,
            UUID requestId,
            Instant staleBefore) {
        if (runInitialisationTime == null || requestId == null || staleBefore == null) {
            throw new IllegalArgumentException("Run, request ID, and stale cutoff cannot be null.");
        }

        String sql = """
                UPDATE model_run_ingestion
                SET status = :persistedStatus,
                    persisted_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP,
                    next_retry_at = NULL,
                    last_error = NULL,
                    active_request_id = NULL
                WHERE run_initialisation_time = :runInitialisationTime
                  AND status = :fetchingStatus
                  AND active_request_id = :requestId
                  AND updated_at < :staleBefore
                  AND persisted_province_count = expected_province_count
                """;
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))
                .addValue("requestId", requestId)
                .addValue("staleBefore", toDatabaseTimestamp(staleBefore))
                .addValue("fetchingStatus", ModelRunStatus.FETCHING.name())
                .addValue("persistedStatus", ModelRunStatus.PERSISTED.name());
        return jdbcTemplate.update(sql, parameters) == 1;
    }

    public boolean failExhaustedFetchingRun(
            Instant runInitialisationTime,
            UUID requestId,
            String errorMessage) {
        if (runInitialisationTime == null || requestId == null
                || errorMessage == null || errorMessage.isBlank()) {
            throw new IllegalArgumentException("Run, request ID, and error message are required.");
        }

        String sql = """
                UPDATE model_run_ingestion
                SET status = :failedStatus,
                    attempt_count = attempt_count + 1,
                    next_retry_at = NULL,
                    last_error = :errorMessage,
                    active_request_id = NULL,
                    updated_at = CURRENT_TIMESTAMP
                WHERE run_initialisation_time = :runInitialisationTime
                  AND status = :fetchingStatus
                  AND active_request_id = :requestId
                  AND attempt_count >= :maxAttemptsBeforeFailure
                """;
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))
                .addValue("requestId", requestId)
                .addValue("errorMessage", errorMessage)
                .addValue("fetchingStatus", ModelRunStatus.FETCHING.name())
                .addValue("failedStatus", ModelRunStatus.FAILED.name())
                .addValue("maxAttemptsBeforeFailure", ModelRunRetryPolicy.MAX_FAILED_ATTEMPTS - 1);
        return jdbcTemplate.update(sql, parameters) == 1;
    }

    public boolean markFailed(Instant runInitialisationTime, String errorMessage) {
        if (runInitialisationTime == null || errorMessage == null || errorMessage.isBlank()) {
            throw new IllegalArgumentException("Model run information and error message cannot be null or blank.");
        }

        String sql = """
                UPDATE model_run_ingestion
                SET status = :failedStatus, next_retry_at = NULL, last_error = :errorMessage,
                    active_request_id = NULL,
                    updated_at = CURRENT_TIMESTAMP
                WHERE run_initialisation_time = :runInitialisationTime
                  AND status IN (:discoveredStatus, :waitingStatus, :fetchingStatus, :retryWaitStatus)
                """;
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("runInitialisationTime", toDatabaseTimestamp(runInitialisationTime))
                .addValue("failedStatus", ModelRunStatus.FAILED.name())
                .addValue("discoveredStatus", ModelRunStatus.DISCOVERED.name())
                .addValue("waitingStatus", ModelRunStatus.WAITING_FOR_AVAILABILITY.name())
                .addValue("fetchingStatus", ModelRunStatus.FETCHING.name())
                .addValue("retryWaitStatus", ModelRunStatus.RETRY_WAIT.name())
                .addValue("errorMessage", errorMessage);
        return jdbcTemplate.update(sql, parameters) == 1;
    }
}
