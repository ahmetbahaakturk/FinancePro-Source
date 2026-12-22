ALTER TABLE financepro.live_batches
    ADD COLUMN IF NOT EXISTS notice_count smallint NOT NULL DEFAULT 0 CHECK (notice_count BETWEEN 0 AND 12),
    ADD COLUMN IF NOT EXISTS delivery_position bigint;
CREATE UNIQUE INDEX IF NOT EXISTS live_delivery_position
    ON financepro.live_batches(installation_id, delivery_position) WHERE delivery_position IS NOT NULL;
