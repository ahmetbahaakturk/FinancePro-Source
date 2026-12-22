-- The rehearsal only accepts a named synthetic fixture. There is no column for SMS content.
CREATE TABLE financepro.rehearsal_installations (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL UNIQUE,
    secret_digest bytea NOT NULL CHECK (octet_length(secret_digest) = 32),
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE financepro.rehearsal_batches (
    installation_id uuid NOT NULL REFERENCES financepro.rehearsal_installations(id) ON DELETE CASCADE,
    id uuid NOT NULL,
    fixture text NOT NULL CHECK (fixture = 'coffee-pair-v1'),
    original_context_version bigint NOT NULL CHECK (original_context_version >= 0),
    original_record_id uuid,
    context_version bigint NOT NULL CHECK (context_version >= original_context_version),
    existing_record_id uuid,
    state text NOT NULL DEFAULT 'queued'
        CHECK (state IN ('queued', 'running', 'ready', 'acknowledged')),
    fence bigint NOT NULL DEFAULT 0 CHECK (fence >= 0),
    lease_until timestamptz,
    decision jsonb,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (installation_id, id),
    CHECK ((state = 'running') = (lease_until IS NOT NULL)),
    CHECK ((state IN ('ready', 'acknowledged')) = (decision IS NOT NULL))
);

-- A ready decision still owns the slot until the phone has durably applied and acknowledged it.
CREATE UNIQUE INDEX rehearsal_one_unacknowledged_batch
    ON financepro.rehearsal_batches (installation_id)
    WHERE state <> 'acknowledged';
CREATE INDEX rehearsal_claimable_batches
    ON financepro.rehearsal_batches (created_at)
    WHERE state IN ('queued', 'running');

CREATE TABLE financepro.rehearsal_receipts (
    installation_id uuid NOT NULL,
    batch_id uuid NOT NULL,
    decision_id uuid NOT NULL,
    status text NOT NULL CHECK (status IN ('applied', 'stale')),
    context_version bigint NOT NULL CHECK (context_version >= 0),
    existing_record_id uuid,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (installation_id, batch_id, decision_id),
    FOREIGN KEY (installation_id, batch_id)
        REFERENCES financepro.rehearsal_batches(installation_id, id) ON DELETE CASCADE
);
