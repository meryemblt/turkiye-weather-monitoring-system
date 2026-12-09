-- ==========================================
-- 1. WEATHER EVENT
-- ==========================================

CREATE TABLE IF NOT EXISTS weather_event (

    event_id UUID PRIMARY KEY,

    event_type VARCHAR(100) NOT NULL,

    schema_version INTEGER NOT NULL
        CHECK (schema_version > 0),

    occurred_at TIMESTAMPTZ NOT NULL,

    source VARCHAR(100) NOT NULL,
    
    model_name VARCHAR(50),

    run_initialisation_time TIMESTAMPTZ,
    
    received_at TIMESTAMPTZ NOT NULL
        DEFAULT CURRENT_TIMESTAMP,

    plate_code SMALLINT NOT NULL
        CHECK (plate_code BETWEEN 1 AND 81),

    province_name VARCHAR(100) NOT NULL,

    requested_latitude DOUBLE PRECISION NOT NULL,

    requested_longitude DOUBLE PRECISION NOT NULL,

    response_latitude DOUBLE PRECISION,

    response_longitude DOUBLE PRECISION,

    elevation DOUBLE PRECISION,

    generation_time_ms DOUBLE PRECISION,

    timezone VARCHAR(100),

    timezone_abbreviation VARCHAR(20),

    utc_offset_seconds INTEGER,

    current_units JSONB,

    hourly_units JSONB

    CONSTRAINT chk_weather_event_model_run_pair CHECK (
        (model_name IS NULL AND run_initialisation_time IS NULL)
        OR
        (model_name IS NOT NULL AND run_initialisation_time IS NOT NULL)
)
);


-- ==========================================
-- 2. CURRENT WEATHER
-- ==========================================

CREATE TABLE IF NOT EXISTS current_weather (

    event_id UUID PRIMARY KEY,

    observed_at TIMESTAMPTZ NOT NULL,

    interval_seconds INTEGER,

    temperature_2m DOUBLE PRECISION,

    relative_humidity_2m DOUBLE PRECISION,

    apparent_temperature DOUBLE PRECISION,

    precipitation DOUBLE PRECISION,

    rain DOUBLE PRECISION,

    snowfall DOUBLE PRECISION,

    weather_code INTEGER,

    cloud_cover DOUBLE PRECISION,

    pressure_msl DOUBLE PRECISION,

    wind_speed_10m DOUBLE PRECISION,

    wind_direction_10m DOUBLE PRECISION,

    wind_gusts_10m DOUBLE PRECISION,

    CONSTRAINT fk_current_weather_event
        FOREIGN KEY (event_id)
        REFERENCES weather_event(event_id)
        ON DELETE CASCADE,

    CONSTRAINT chk_interval_positive
        CHECK (interval_seconds IS NULL OR interval_seconds > 0)
);


-- ==========================================
-- 3. HOURLY FORECAST
-- ==========================================

CREATE TABLE IF NOT EXISTS hourly_forecast (

    event_id UUID NOT NULL,

    forecast_time TIMESTAMPTZ NOT NULL,

    temperature_2m DOUBLE PRECISION,

    relative_humidity_2m DOUBLE PRECISION,

    apparent_temperature DOUBLE PRECISION,

    precipitation DOUBLE PRECISION,

    rain DOUBLE PRECISION,

    snowfall DOUBLE PRECISION,

    weather_code INTEGER,

    cloud_cover DOUBLE PRECISION,

    pressure_msl DOUBLE PRECISION,

    wind_speed_10m DOUBLE PRECISION,

    wind_direction_10m DOUBLE PRECISION,

    wind_gusts_10m DOUBLE PRECISION,

    PRIMARY KEY (event_id, forecast_time),

    CONSTRAINT fk_hourly_weather_event
        FOREIGN KEY (event_id)
        REFERENCES weather_event(event_id)
        ON DELETE CASCADE
);


-- ==========================================
-- 4. MODEL RUN INGESTION
-- ==========================================

CREATE TABLE IF NOT EXISTS model_run_ingestion (

    id BIGSERIAL PRIMARY KEY,

    model_name VARCHAR(50) NOT NULL,

    run_initialisation_time TIMESTAMPTZ NOT NULL,

    available_at TIMESTAMPTZ NOT NULL,

    safe_to_fetch_at TIMESTAMPTZ NOT NULL,

    status VARCHAR(30) NOT NULL,

    attempt_count INTEGER NOT NULL DEFAULT 0,

    next_retry_at TIMESTAMPTZ,

    expected_province_count SMALLINT NOT NULL DEFAULT 81,

    persisted_province_count SMALLINT NOT NULL DEFAULT 0,

    last_error TEXT,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    persisted_at TIMESTAMPTZ,

    CONSTRAINT uq_model_run
        UNIQUE (model_name, run_initialisation_time),

    CONSTRAINT chk_expected_province_count
        CHECK (expected_province_count = 81),

    CONSTRAINT chk_persisted_at
        CHECK (
            (status = 'PERSISTED' AND persisted_at IS NOT NULL)
            OR
            (status <> 'PERSISTED' AND persisted_at IS NULL)
        ),

    CONSTRAINT chk_persisted_status
        CHECK (
            status <> 'PERSISTED'
            OR persisted_province_count = expected_province_count
        ),

    CONSTRAINT chk_attempt_count
        CHECK (attempt_count >= 0),

    CONSTRAINT chk_persisted_province_count
        CHECK (
            persisted_province_count >= 0
            AND persisted_province_count <= expected_province_count
        ),

    CONSTRAINT chk_model_run_status
        CHECK (
            status IN (
                'DISCOVERED',
                'WAITING_FOR_AVAILABILITY',
                'FETCHING',
                'RETRY_WAIT',
                'PERSISTED',
                'FAILED'
            )
        )
);

-- ==========================================
-- 5. MODEL RUN PROVINCE INGESTION
-- ==========================================

CREATE TABLE IF NOT EXISTS model_run_province_ingestion (

    model_name VARCHAR(50) NOT NULL,

    run_initialisation_time TIMESTAMPTZ NOT NULL,

    plate_code SMALLINT NOT NULL,

    province_name VARCHAR(100) NOT NULL,

    persisted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_model_run_province_ingestion
        PRIMARY KEY (
            model_name,
            run_initialisation_time,
            plate_code
        ),

    CONSTRAINT chk_model_run_province_plate_code
        CHECK (plate_code BETWEEN 1 AND 81),

    CONSTRAINT fk_model_run_province_ingestion_run
        FOREIGN KEY (model_name, run_initialisation_time)
        REFERENCES model_run_ingestion (
            model_name,
            run_initialisation_time
        )
        ON DELETE CASCADE
);

-- ==========================================
-- 4. INDEXES
-- ==========================================

CREATE INDEX IF NOT EXISTS idx_weather_event_province_time
    ON weather_event (plate_code, occurred_at DESC);

CREATE INDEX IF NOT EXISTS idx_current_weather_observed_at
    ON current_weather (observed_at);

CREATE INDEX IF NOT EXISTS idx_hourly_forecast_time
    ON hourly_forecast (forecast_time);

-- Model run indexes
CREATE INDEX IF NOT EXISTS idx_model_run_ingestion_initialisation
    ON model_run_ingestion (model_name, run_initialisation_time DESC);

CREATE INDEX IF NOT EXISTS idx_model_run_ingestion_status
    ON model_run_ingestion (status, next_retry_at);