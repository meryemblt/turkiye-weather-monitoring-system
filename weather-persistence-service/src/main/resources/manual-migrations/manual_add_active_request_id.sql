-- Manual migration. Run after reviewing the current model_run_ingestion schema.
-- The nullable column is added without changing existing run records.
BEGIN;

ALTER TABLE public.model_run_ingestion
    ADD COLUMN IF NOT EXISTS active_request_id UUID;

DO $$
DECLARE
    column_type OID;
    column_is_not_null BOOLEAN;
BEGIN
    SELECT a.atttypid, a.attnotnull
    INTO column_type, column_is_not_null
    FROM pg_attribute a
    WHERE a.attrelid = 'public.model_run_ingestion'::regclass
      AND a.attname = 'active_request_id'
      AND a.attnum > 0
      AND NOT a.attisdropped;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'model_run_ingestion.active_request_id was not created';
    END IF;

    IF column_type <> 'uuid'::regtype OR column_is_not_null THEN
        RAISE EXCEPTION 'model_run_ingestion.active_request_id must be nullable UUID';
    END IF;
END
$$;

COMMIT;
