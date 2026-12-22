-- Run after migration as the schema owner or database administrator.
DO $$
BEGIN
    IF current_database() <> 'financepro_personal' THEN
        RAISE EXCEPTION 'Apply payment grants only to financepro_personal';
    END IF;
END
$$;

BEGIN;
GRANT CONNECT ON DATABASE financepro_personal TO financepro_payments;
GRANT USAGE ON SCHEMA financepro TO financepro_payments;
GRANT SELECT ON financepro.rehearsal_schema_version TO financepro_payments;
GRANT SELECT, INSERT ON financepro.rehearsal_installations TO financepro_payments;
-- PostgreSQL requires an UPDATE privilege for SELECT ... FOR UPDATE on the owning installation.
GRANT UPDATE (id) ON financepro.rehearsal_installations TO financepro_payments;
GRANT SELECT, INSERT, UPDATE ON financepro.rehearsal_batches TO financepro_payments;
GRANT SELECT, INSERT ON financepro.rehearsal_receipts TO financepro_payments;
GRANT SELECT, INSERT, UPDATE ON financepro.live_batches TO financepro_payments;
GRANT SELECT, INSERT ON financepro.backup_keycheck TO financepro_payments;
GRANT SELECT, INSERT ON financepro.backup_recoveries TO financepro_payments;
GRANT SELECT, INSERT, UPDATE ON financepro.backup_heads TO financepro_payments;
GRANT SELECT, INSERT, UPDATE, DELETE ON financepro.backup_blobs TO financepro_payments;
GRANT UPDATE (secret_digest) ON financepro.rehearsal_installations TO financepro_payments;
GRANT SELECT, INSERT, UPDATE ON financepro.provider_connections TO financepro_payments;
COMMIT;
