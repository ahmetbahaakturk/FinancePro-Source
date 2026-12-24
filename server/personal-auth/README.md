# Personal edition sign-in

> **Legacy component.** The current [Android editions](../../README.md#choose-an-edition) do not use this service. References below to APK configuration, sign-in, server sync or mobile tests describe the previous client only. No server setup is needed for Android.

The personal Android edition uses a dedicated Supabase Auth instance on the VPS. An example HTTPS base is `https://finance.example.invalid/financepro-auth/v1`. Google OAuth returns to `https://finance.example.invalid/financepro-auth/v1/callback`. Auth returns the authorization code to `com.financepro.budget.personal://auth/callback`. The app verifies the exchange using its locally stored PKCE verifier.

## Server configuration

1. Create a Google **Web application** OAuth client with your own HTTPS Auth base followed by `/callback`. If the OAuth consent screen is in Testing, add the owner account as a test user. [Supabase OAuth setup](https://supabase.com/docs/guides/self-hosting/self-hosted-oauth)
2. Give `financepro_auth` the `CONNECT` privilege on `financepro_personal`. Install the hooks with PostgreSQL 17 as administrator, replacing the fictional email with your own verified lowercase Google address. Use `psql -d financepro_personal -v owner_email=owner@example.invalid -f auth-hooks.sql`. It creates the Auth schema for this role, configures the role's migration search path and installs the enrollment and token hooks. The role needs no access to the app schema.
3. Copy [`.env.example`](.env.example) to a private `.env` in this directory, replace the placeholders with your own server values and start the Compose service. The public signing issuer is the Auth base URL. The service joins `financepro-personal-db` and `edge-public` and uses Docker port 9999.
4. Replace `finance.example.invalid` with your Auth hostname in the gateway snippets. Install them in `/etc/nginx/conf.d/financepro-auth/` inside the gateway container and include `locations.conf` in the apex HTTPS server. Test the gateway configuration before reloading. The gateway exposes Google PKCE authorization, callback, token exchange and refresh, user validation, and local-session logout.

## Owner enforcement

Use the same owner address for the hooks, Android build and payment service. Signup requires the exact email and a Google-verified provider response. Access tokens and refreshes additionally require a verified Google identity in Auth's tables. Protected APIs should verify the JWT signature, expiry, issuer and audience and require `financepro_owner: true`. The app also checks the profile from Auth before opening the personal budget.

Run `test-auth-hooks.sql` as PostgreSQL administrator in the personal database after GoTrue migrations finish. The test uses the Auth role and rolls back. It covers the owner, another email, an unverified identity, unauthorized authentication methods and session refresh. The final Google sign-in requires the owner to choose their account on a device.
