-- Owner identity survives reinstall and installation credential rotation.
CREATE TABLE IF NOT EXISTS financepro.backup_keycheck (
    singleton boolean PRIMARY KEY CHECK (singleton),
    sealed bytea NOT NULL
);
CREATE TABLE IF NOT EXISTS financepro.backup_heads (
    owner_id uuid PRIMARY KEY,
    revision bigint NOT NULL CHECK (revision > 0),
    manifest bytea NOT NULL,
    saved_at timestamptz NOT NULL
);
CREATE TABLE IF NOT EXISTS financepro.backup_blobs (
    owner_id uuid NOT NULL,
    address bytea NOT NULL CHECK (octet_length(address) = 32),
    sealed bytea NOT NULL,
    bytes integer NOT NULL CHECK (bytes BETWEEN 1 AND 1048576),
    retained boolean NOT NULL DEFAULT false,
    touched_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY(owner_id, address)
);
CREATE INDEX IF NOT EXISTS backup_staging_expiry ON financepro.backup_blobs(owner_id, touched_at) WHERE NOT retained;
CREATE TABLE IF NOT EXISTS financepro.backup_recoveries (
    owner_id uuid NOT NULL,
    request_id uuid NOT NULL,
    PRIMARY KEY(owner_id, request_id)
);
