-- Keep the deployed rehearsal schema marker readable by the previous release for rollback.
CREATE TABLE IF NOT EXISTS financepro.live_batches (
    installation_id uuid NOT NULL REFERENCES financepro.rehearsal_installations(id) ON DELETE CASCADE,
    id uuid NOT NULL,
    events_digest bytea NOT NULL CHECK (octet_length(events_digest)=32),
    fence bigint NOT NULL DEFAULT 0,
    lease_until timestamptz NOT NULL DEFAULT '-infinity',
    attempt_day date NOT NULL,
    attempts_today integer NOT NULL DEFAULT 0 CHECK (attempts_today BETWEEN 0 AND 3),
    decision jsonb,
    PRIMARY KEY (installation_id,id)
);
CREATE INDEX IF NOT EXISTS live_daily_calls ON financepro.live_batches (installation_id, attempt_day);
