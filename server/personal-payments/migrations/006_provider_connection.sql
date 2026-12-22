CREATE TABLE IF NOT EXISTS financepro.provider_connections (
    owner_id uuid PRIMARY KEY,
    provider text NOT NULL,
    model text NOT NULL,
    key_ciphertext bytea NOT NULL,
    revision bigint NOT NULL CHECK (revision > 0)
);
