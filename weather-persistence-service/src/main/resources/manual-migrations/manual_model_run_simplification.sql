-- Manual migration. Review and back up the database before execution.
-- This script preserves run/event rows and refuses to drop a non-empty province table.
BEGIN;

DO $$
BEGIN
    IF to_regclass('public.model_run_province_ingestion') IS NULL THEN
        RAISE EXCEPTION 'Expected public.model_run_province_ingestion table was not found';
    END IF;

    IF EXISTS (SELECT 1 FROM public.model_run_province_ingestion LIMIT 1) THEN
        RAISE EXCEPTION 'model_run_province_ingestion is not empty; migration stopped without removing it';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM public.model_run_ingestion
        WHERE model_name IS DISTINCT FROM 'dwd_icon_eu'
    ) THEN
        RAISE EXCEPTION 'Unexpected model_name in model_run_ingestion; review records before migration';
    END IF;

    IF EXISTS (
        SELECT run_initialisation_time
        FROM public.model_run_ingestion
        GROUP BY run_initialisation_time
        HAVING COUNT(*) > 1
    ) THEN
        RAISE EXCEPTION 'Duplicate run_initialisation_time values prevent the new unique constraint';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM public.weather_event
        WHERE model_name IS NOT NULL
          AND model_name <> 'dwd_icon_eu'
    ) THEN
        RAISE EXCEPTION 'Unexpected model_name in weather_event; review records before migration';
    END IF;

    IF EXISTS (
        SELECT run_initialisation_time, plate_code
        FROM public.weather_event
        WHERE event_type = 'weather.forecast.created'
          AND run_initialisation_time IS NOT NULL
        GROUP BY run_initialisation_time, plate_code
        HAVING COUNT(*) > 1
    ) THEN
        RAISE EXCEPTION 'Duplicate forecast event per run and province; review before adding unique index';
    END IF;
END
$$;

-- This table is empty (checked above) and must be removed before its referenced
-- model_run_ingestion unique constraint can be changed.
DROP TABLE public.model_run_province_ingestion;

-- Drop the old composite index/constraint before removing its model_name column.
DROP INDEX IF EXISTS public.idx_model_run_ingestion_initialisation;
ALTER TABLE public.model_run_ingestion
    DROP CONSTRAINT IF EXISTS uq_model_run,
    DROP COLUMN model_name;
ALTER TABLE public.model_run_ingestion
    ADD CONSTRAINT uq_model_run UNIQUE (run_initialisation_time);

ALTER TABLE public.weather_event
    DROP CONSTRAINT IF EXISTS chk_weather_event_model_run_pair,
    DROP COLUMN model_name;

DO $$
DECLARE
    forecast_index_oid OID := to_regclass('public.uq_weather_event_forecast_run_province');
    index_is_unique BOOLEAN;
    index_is_valid BOOLEAN;
    indexed_table_oid OID;
    key_column_count INTEGER;
    total_column_count INTEGER;
    first_key_column TEXT;
    second_key_column TEXT;
    index_predicate TEXT;
BEGIN
    IF forecast_index_oid IS NULL THEN
        EXECUTE 'CREATE UNIQUE INDEX uq_weather_event_forecast_run_province
                 ON public.weather_event (run_initialisation_time, plate_code)
                 WHERE event_type = ''weather.forecast.created''
                   AND run_initialisation_time IS NOT NULL';
    ELSE
        SELECT i.indisunique,
               i.indisvalid,
               i.indrelid,
               i.indnkeyatts,
               i.indnatts,
               pg_get_indexdef(i.indexrelid, 1, TRUE),
               pg_get_indexdef(i.indexrelid, 2, TRUE),
               pg_get_expr(i.indpred, i.indrelid)
        INTO index_is_unique,
             index_is_valid,
             indexed_table_oid,
             key_column_count,
             total_column_count,
             first_key_column,
             second_key_column,
             index_predicate
        FROM pg_index i
        JOIN pg_class idx ON idx.oid = i.indexrelid
        JOIN pg_namespace idx_schema ON idx_schema.oid = idx.relnamespace
        WHERE i.indexrelid = forecast_index_oid
          AND idx_schema.nspname = 'public'
          AND idx.relkind = 'i';

        IF NOT FOUND THEN
            RAISE EXCEPTION 'public.uq_weather_event_forecast_run_province exists but is not a regular index';
        END IF;

        IF NOT index_is_unique
           OR NOT index_is_valid
           OR indexed_table_oid <> 'public.weather_event'::regclass
           OR key_column_count <> 2
           OR total_column_count <> 2
           OR first_key_column <> 'run_initialisation_time'
           OR second_key_column <> 'plate_code'
           OR index_predicate IS NULL
           OR regexp_replace(
                regexp_replace(lower(index_predicate), '::(text|character varying|varchar)', '', 'g'),
                '[[:space:]()]', '', 'g'
              ) <> 'event_type=''weather.forecast.created''andrun_initialisation_timeisnotnull'
        THEN
            RAISE EXCEPTION 'Existing uq_weather_event_forecast_run_province index does not match the required unique key and predicate';
        END IF;
    END IF;
END
$$;

COMMIT;
