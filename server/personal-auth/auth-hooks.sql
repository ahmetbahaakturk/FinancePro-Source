\set ON_ERROR_STOP on
BEGIN;

DO $$
BEGIN
    IF current_database() <> 'financepro_personal' THEN
        RAISE EXCEPTION 'FinancePro Auth hooks must be installed in financepro_personal';
    END IF;
END
$$;

CREATE SCHEMA IF NOT EXISTS auth AUTHORIZATION financepro_auth;
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_namespace
        WHERE nspname = 'auth' AND pg_get_userbyid(nspowner) = 'financepro_auth'
    ) THEN
        RAISE EXCEPTION 'The auth schema must be owned by financepro_auth';
    END IF;
END
$$;
-- GoTrue initializes its migration tracker in the connection's default schema.
ALTER ROLE financepro_auth IN DATABASE financepro_personal SET search_path TO auth;

CREATE SCHEMA IF NOT EXISTS auth_guard;
REVOKE ALL ON SCHEMA auth_guard FROM PUBLIC;
GRANT USAGE ON SCHEMA auth_guard TO financepro_auth;

CREATE OR REPLACE FUNCTION auth_guard.owner_email()
RETURNS text
LANGUAGE sql
IMMUTABLE
SET search_path = pg_catalog
RETURN :'owner_email'::text;

DO $$
BEGIN
    IF auth_guard.owner_email() !~ '^[^@[:space:]]+@[^@[:space:]]+$' THEN
        RAISE EXCEPTION 'Configure a single Google owner email';
    END IF;
END
$$;

CREATE OR REPLACE FUNCTION auth_guard.before_user_created(event jsonb)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SET search_path = pg_catalog
AS $$
BEGIN
    -- GoTrue populates these fields from the validated Google provider response.
    IF event #>> '{user,email}' IS DISTINCT FROM auth_guard.owner_email()
        OR event #>> '{user,app_metadata,provider}' IS DISTINCT FROM 'google'
        OR event #> '{user,user_metadata,email_verified}' IS DISTINCT FROM 'true'::jsonb
    THEN
        RETURN '{"error":{"http_code":403,"message":"This Google account is not allowed."}}'::jsonb;
    END IF;

    RETURN '{}'::jsonb;
END
$$;

CREATE OR REPLACE FUNCTION auth_guard.custom_access_token(event jsonb)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SET search_path = pg_catalog
AS $$
DECLARE
    owner_email text := auth_guard.owner_email();
    claims jsonb := event -> 'claims';
    method text := event ->> 'authentication_method';
BEGIN
    -- An Auth user's mutable metadata is not evidence of an approved identity.
    -- GoTrue invokes this within its token transaction so the first Google identity is visible.
    IF method IS NULL OR method NOT IN ('oauth', 'token_refresh')
        OR claims ->> 'email' IS DISTINCT FROM owner_email
        OR claims ->> 'role' IS DISTINCT FROM 'authenticated'
        OR claims #>> '{app_metadata,provider}' IS DISTINCT FROM 'google'
        OR NOT EXISTS (
            SELECT 1
            FROM auth.identities AS identity
            WHERE identity.user_id = (event ->> 'user_id')::uuid
              AND identity.provider = 'google'
              AND identity.email = owner_email
              AND identity.identity_data -> 'email_verified' = 'true'::jsonb
        )
    THEN
        RETURN '{"error":{"http_code":403,"message":"This Google account is not allowed."}}'::jsonb;
    END IF;

    RETURN jsonb_build_object('claims', claims || '{"financepro_owner":true}'::jsonb);
END
$$;

REVOKE ALL ON FUNCTION auth_guard.owner_email() FROM PUBLIC;
REVOKE ALL ON FUNCTION auth_guard.before_user_created(jsonb) FROM PUBLIC;
REVOKE ALL ON FUNCTION auth_guard.custom_access_token(jsonb) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION auth_guard.owner_email() TO financepro_auth;
GRANT EXECUTE ON FUNCTION auth_guard.before_user_created(jsonb) TO financepro_auth;
GRANT EXECUTE ON FUNCTION auth_guard.custom_access_token(jsonb) TO financepro_auth;

COMMIT;
