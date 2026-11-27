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
-- 4. INDEXES
-- ==========================================

CREATE INDEX IF NOT EXISTS idx_weather_event_province_time
    ON weather_event (plate_code, occurred_at DESC);

CREATE INDEX IF NOT EXISTS idx_current_weather_observed_at
    ON current_weather (observed_at);

CREATE INDEX IF NOT EXISTS idx_hourly_forecast_time
    ON hourly_forecast (forecast_time);
