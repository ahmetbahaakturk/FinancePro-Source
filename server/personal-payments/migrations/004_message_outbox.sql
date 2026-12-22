-- A single row owns both the immutable pending input and its eventual receipt.
ALTER TABLE financepro.live_batches ADD COLUMN IF NOT EXISTS pending_message bytea;
CREATE INDEX IF NOT EXISTS live_messages_waiting ON financepro.live_batches (lease_until)
    WHERE pending_message IS NOT NULL AND decision IS NULL;
