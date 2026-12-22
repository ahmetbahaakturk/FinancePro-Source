\set ON_ERROR_STOP on
BEGIN;

SET LOCAL ROLE financepro_auth;

DO $$
DECLARE
    owner_email text := auth_guard.owner_email();
    user_id uuid := gen_random_uuid();
    google_subject text := gen_random_uuid()::text;
    signup_event jsonb := jsonb_build_object('user', jsonb_build_object(
        'email', owner_email,
        'app_metadata', '{"provider":"google"}'::jsonb,
        'user_metadata', '{"email_verified":true}'::jsonb
    ));
    token_event jsonb := jsonb_build_object(
        'user_id', user_id,
        'authentication_method', 'oauth',
        'claims', jsonb_build_object(
            'email', owner_email,
            'role', 'authenticated',
            'app_metadata', '{"provider":"google"}'::jsonb
        )
    );
    denied jsonb := '{"error":{"http_code":403,"message":"This Google account is not allowed."}}'::jsonb;
BEGIN
    IF auth_guard.before_user_created(signup_event) IS DISTINCT FROM '{}'::jsonb THEN
        RAISE EXCEPTION 'Verified Google owner should be allowed';
    END IF;
    IF auth_guard.before_user_created(jsonb_set(
        signup_event, '{user,email}', '"another@example.invalid"'
    )) IS DISTINCT FROM denied THEN
        RAISE EXCEPTION 'Different Google email should be denied';
    END IF;
    IF auth_guard.before_user_created(jsonb_set(
        signup_event, '{user,app_metadata,provider}', '"email"'
    )) IS DISTINCT FROM denied THEN
        RAISE EXCEPTION 'Email provider should be denied';
    END IF;
    IF auth_guard.before_user_created(jsonb_set(
        signup_event, '{user,user_metadata,email_verified}', 'false'
    )) IS DISTINCT FROM denied THEN
        RAISE EXCEPTION 'Unverified Google email should be denied';
    END IF;
    IF auth_guard.before_user_created(signup_event #- '{user,user_metadata}') IS DISTINCT FROM denied THEN
        RAISE EXCEPTION 'Missing provider evidence should be denied';
    END IF;
    IF auth_guard.custom_access_token(token_event) IS DISTINCT FROM denied THEN
        RAISE EXCEPTION 'Token claims without a linked Google identity should be denied';
    END IF;

    INSERT INTO auth.users (id) VALUES (user_id);
    INSERT INTO auth.identities (user_id, provider_id, provider, identity_data)
    VALUES (user_id, google_subject, 'google', jsonb_build_object(
        'sub', google_subject, 'email', owner_email, 'email_verified', false
    ));
    IF auth_guard.custom_access_token(token_event) IS DISTINCT FROM denied THEN
        RAISE EXCEPTION 'Unverified linked Google identity should be denied';
    END IF;
    UPDATE auth.identities
    SET identity_data = jsonb_set(identity_data, '{email_verified}', 'true')
    WHERE provider_id = google_subject;

    IF auth_guard.custom_access_token(token_event) #> '{claims,financepro_owner}'
        IS DISTINCT FROM 'true'::jsonb THEN
        RAISE EXCEPTION 'Verified Google owner should obtain an owner token';
    END IF;
    IF auth_guard.custom_access_token(jsonb_set(token_event, '{authentication_method}', '"token_refresh"'))
        #> '{claims,financepro_owner}' IS DISTINCT FROM 'true'::jsonb THEN
        RAISE EXCEPTION 'Verified Google owner should be able to refresh the token';
    END IF;
    IF auth_guard.custom_access_token(jsonb_set(
        token_event, '{claims,email}', '"another@example.invalid"'
    )) IS DISTINCT FROM denied THEN
        RAISE EXCEPTION 'Different email should be denied even with a valid identity';
    END IF;
    IF auth_guard.custom_access_token(jsonb_set(
        token_event, '{authentication_method}', '"password"'
    )) IS DISTINCT FROM denied THEN
        RAISE EXCEPTION 'Password authentication should be denied';
    END IF;
    IF auth_guard.custom_access_token(token_event #- '{authentication_method}') IS DISTINCT FROM denied THEN
        RAISE EXCEPTION 'Missing authentication method should be denied';
    END IF;

    RAISE NOTICE 'FinancePro signup, token, and refresh checks passed.';
END
$$;

ROLLBACK;
