# Personal payment service

> **Legacy component.** The current [Android editions](../../README.md#choose-an-edition) do not use this service. References below to APK configuration, sign-in, server sync or mobile tests describe the previous client only. No server setup is needed for Android.

The personal APK can submit structured signals for ledger reconciliation through the live route. The service validates the installation and owner, classifies new batches with the owner's active model connection, and returns decisions for the local budget. The original coffee fixture remains available as a separate delivery exercise.

**Before enabling capture**, read [what leaves the device](../../PRIVACY.md) and [how to isolate credentials](../../SECURITY.md#keep-configuration-separate). With a configured queue, the server can receive and retain messages before a provider key is available. The worker uses the connection active when it processes a job. Changing providers can therefore affect previously accepted messages.

## Live budget decisions

### Personal budget snapshots

Run `python integration/android_roundtrip.py emulator-PORT --backup-reinstall` after building the personal debug and instrumentation APKs. The fixture creates a disposable Android user and PostgreSQL instance, drops successful upload and recovery responses, restarts the client and reinstalls it. It verifies attachment bytes, edits made while offline, automatic uploads on reconnection, and explicit handling of conflicting changes.

The APK may back up its budget archive to the owner's PostgreSQL database over authenticated HTTPS. The key for AES-256-GCM is supplied independently as `FINANCEPRO_BACKUP_KEY` (standard Base64 of 32 random bytes). The operator must retain that exact key across deployments and PostgreSQL restores. The service checks a persisted encrypted marker before enabling a configured key. Keep a separate protected copy of the key and the PostgreSQL backup for VPS disaster recovery. The service opens the archive chunks in memory to verify the complete snapshot. This is server-side encryption at rest.

All backup routes require the owner's verified Google session and installation headers. A replacement phone opens the latest snapshot after a fresh Google sign-in and claims its revision with `PUT /backup/recover`. The service rotates the installation secret and returns the existing canonical installation UUID. The phone records the claim before starting it so a lost reply can be retried. The registered phone then downloads, checks and imports the complete snapshot. A long download can continue across refreshed access tokens and reuse verified chunks. A retired device loses write access. Previous AI receipts remain linked to the canonical UUID.

| Endpoint | Result |
| --- | --- |
| `GET /backup/head` | Current revision, save time, archive length, SHA-256 and ordered chunk digests. Revision zero means no snapshot. |
| `HEAD /backup/blobs/{sha256}` | Checks for an existing chunk and extends the lease on staged content. |
| `PUT /backup/blobs/{sha256}` | Stages and verifies one binary chunk up to 1 MiB. Repeated uploads are safe. |
| `GET /backup/blobs/{sha256}` | Retrieves one verified owner's chunk. |
| `PUT /backup/head` | Accepts `base_revision`, `bytes`, `sha256` and `chunks`. Checks every chunk and the assembled digest before an atomic revision change. A stale writer receives HTTP 409. |
| `PUT /backup/recover` | Accepts `revision`. Rebinding requires recent Google authentication. Retrying with the already-bound secret returns the canonical UUID. |

A complete archive is limited to 512 MiB. Active and staged chunks share a 2 GiB per-owner allowance and a limit of 16,384 distinct chunks. The current revision's chunks remain pinned. Retired and uncommitted chunks become eligible for collection after 24 hours, on a subsequent new upload. The production gateway streams backup requests and responses separately from the payment endpoints. Raw SMS, authentication credentials and operating-system permissions are outside the Android archive format.

### Payment notice interpretation

`PUT /live/messages/{batch_uuid}` accepts masked notification or payment-SMS wording from the registered owner installation. The 32 KiB request contains up to 12 events, 32 known merchant aliases and 12 nearby AI transactions. The structured model result is validated against the source and the income/expense catalog. A matching earlier notification can attach to an existing movement. Durable result receipts are encrypted with an installation-specific key and bound to the owner, installation and batch. Retries use the same result even if the owner's category preferences have changed. Before calling the provider, the route commits the first accepted input and context as encrypted `pending_message` on the batch row. The queue uses an AES-GCM key derived from the persistent server key with a separate purpose. It wraps only the installation's derived receipt key. A background worker resumes pending batches after phone disconnects and service restarts. The worker and HTTP handler use the same 60-second fenced lease and daily quotas. There is no age-based expiry for unprocessed messages. A successful decision replaces the pending ciphertext in the same database update. Until then the Android client also retains its own copy and retries. The budget snapshot excludes this queue. Turning off a source clears its local pending events. Already accepted server work can finish. Run `TestProviderPaymentNotices` under the opt-in synthetic provider test switch to exercise it without accessing a real inbox.

The personal Android app uses `PUT /live/inbox/{batch_uuid}` for durable admission (HTTP 202). `GET /live/results/{after}` returns the next committed result and the number of pending notices. Position zero starts replay. Both routes verify the current owner and installation. Keys for the authenticated result feed are independent of the phone secret, so rotating the device binding preserves delivery. The feed stores verified accounting fields and event headers in encrypted form. The original synchronous route continues to work. Receipts completed before this migration can enter the feed when the original phone resubmits the source events.

### Earlier structured-signal API

`PUT /live/batches/{batch_uuid}` accepts up to 12 events and 32 recent ledger entries in 32 KiB of JSON. An event contains a UUID and revision, a timestamp, an SMS or bank-notification channel, a device-derived source digest, financial clue codes, possible amounts in ISO currency minor units and an optional reference digest. Each prior ledger entry contains its UUID, direction, amount, currency, timestamp and optional reference digest. The service rejects free-text fields. Account identifiers, parties, notification text, SMS bodies, descriptions and bank names have no field in the contract.

The model sees batch-local aliases for the event, source, reference and prior IDs. It receives amounts, times and clues with Responses storage disabled. Go checks complete event coverage, direction, original monetary evidence and the target of each proposed attachment. A completed purchase can create an expense. A supported credit can create income. A transfer between the owner's accounts has no effect on the income or expense totals. A matching reference can join a delayed message to an existing movement. Equal prices alone cannot establish that match. Ambiguous evidence yields a pending decision. Failed attempts can be ignored.

The response includes `batch_id` and groups of `event_ids` with `action`, `kind`, `amount_minor`, `currency`, `target` and `category`. Newly created expenses use `category_other`. Income can also use `category_salary` or `category_refund` when supported. The device owns transaction dates, labels and the ledger.

Retry the original event revisions in their original order using the same batch UUID. The database stores a digest and compact decision so a lost response can be replayed. Amounts and currencies are reconstructed from the request on replay. Each installation can start at most 100 upstream attempts per UTC day, including up to three attempts per batch. A concurrent attempt receives HTTP 503. An exhausted quota returns HTTP 429 with a `Retry-After` delay. An event change under an existing batch UUID returns HTTP 409. These records persist with the device binding and cascade when the operator removes it.

**24 November 2026.** The personal APK and Go service implement a fixed coffee-purchase exercise. After Google sign-in, open **More → Payment test → Run payment test**. The result is one **Ada Kahve · −TRY 150.00** sample expense supported by two synthetic sources. **Verify delivery again** repeats the same delivery. **Enter this sample expense manually** exercises linking the evidence to an existing entry. Pending work resumes when the sheet reopens.

Android sends `coffee-pair-v1`, a context revision and an optional sample record UUID. The two fictional bank messages are defined in Go. The endpoint accepts that named fixture only. The exercise requires network access and the owner's authenticated installation. It runs without reading SMS, observing notifications or calling an AI provider. The sample entry, evidence and receipts live in `personal_payment_sample.db` inside the personal APK. Its budget totals and the public APK keep their existing data.

## Service and storage

The Go process serves HTTP and claims jobs from PostgreSQL. The schema owner runs the versioned migration. The limited `financepro_payments` role operates the installation, job and receipt tables. A unique index permits one unacknowledged batch per installation. A lease allows a new worker to recover abandoned work. The phone commits the sample expense and decision receipt to SQLite together. It can resend the receipt after a connection failure. A manual entry that changed the context causes a new evaluation against that sample record.

| Method and path | Purpose |
| --- | --- |
| `PUT /installation` | Register or verify the owner's installation and 256-bit credential. |
| `GET /model-connection` | Read the provider/model catalog, active selection, revision and presence of a key. |
| `PUT /model-connection` | Test the candidate using a fictional purchase, then atomically activate it if the revision still matches. |
| `PUT /live/messages/{batch}` | Interpret masked wording, select a merchant and category, or retrieve a confirmed result. |
| `PUT /live/batches/{batch}` | Reconcile structured events or retrieve a completed decision. |
| `PUT /batches/{batch}` | Submit or replay the named sample with the same request body. |
| `GET /batches/{batch}` | Retrieve job status and its stored decision. |
| `GET /model-evaluation` | Read the latest completed synthetic Luna evaluation for this build's suite. An owner session and registered installation are required. |
| `PUT /batches/{batch}/receipts/{decision}` | Acknowledge the applied result or request another decision for a newer sample context. |
| `GET /healthz`, `GET /readyz` | Probe the process or its database connection. |

Protected routes require the owner's bearer token plus `X-Installation-ID` and `X-Installation-Secret`. Go validates the token with the dedicated FinancePro Auth service. It checks the verified Google owner profile, matching token subject, issuer, audience, role, validity period and owner claim. A 409 signals a conflicting batch, payload or receipt. A 403 can indicate a mismatched installation credential.

### Synthetic model status

The service exposes `GET /model-evaluation` with no request body or query. Its JSON response contains `model`, `state`, `passed` and `total`. A completed run also includes `evaluated_at` in RFC 3339 UTC. The three states are `not_evaluated`, `passed` and `failed`. A malformed or partially written report returns HTTP 503. An absent report or one from an older suite returns `not_evaluated`. Polling only reads the operator's latest report. It cannot start a paid model call or activate bank capture.

To publish a result, create the operator-owned `model-reports` directory next to the Compose file. Run the [synthetic evaluation](cmd/model-eval/README.md) with `go run ./cmd/model-eval -report model-reports/luna.json` on a host with the provider credential. Install the resulting file in that directory on the deployment host. A completed run replaces the report even when some decisions fail. A provider error before completion leaves the earlier timestamped result intact. Compare Sol using a separate file. Compose mounts the directory read-only and sets `MODEL_EVALUATION_REPORT` for the service. Restrict write access to the operator and allow the container user 65532 to read reports. The report lists synthetic case outcomes and suite fingerprint. It contains no message text or credentials.

## Compose deployment

Run these commands from this directory. The deployment uses the existing `financepro-personal-db` and `edge-public` Docker networks, the `financepro_personal` database and its `financepro` schema. Create the limited `financepro_payments` login on that database. Use [the runtime template](runtime.env.example) for the payment service. Prepare two ignored, owner-readable files on the deployment host. Both contain `DATABASE_URL` with the required authentication and connection settings. Use the schema owner's login in `migration.env` and the limited login in `runtime.env`. Keep production credentials out of build arguments, images and terminal output.

```sh
docker compose build payments
docker run --rm --network financepro-personal-db --env-file migration.env financepro-personal-payments:local migrate
```

Apply the supplied grants using a schema-owner or administrator connection already configured for `psql` in `financepro_personal`. Then start the runtime. The grants cover schema access, installation registration, row locking, job processing and receipts. [Database grants](grants.sql)

For provider selection, apply migration 006 and refresh the runtime grants before starting the new image. The server uses its persistent encryption key to protect the owner’s provider credential with authenticated encryption bound to the owner, provider and model. All candidate tests and subsequent financial requests use the chosen provider’s fixed HTTPS endpoint. An empty key can reuse the active provider’s credential. For a new installation, configure your own key in **AI connection**. No provider receives model input without a credential for that owner. A probe never mutates the ledger. Run `TestProviderConnectionLive` with `FINANCEPRO_TEST_PROVIDER_CONNECTION=1` and an operator-provided `OPENAI_API_KEY` for a single paid synthetic check. Catalog references: [OpenAI](https://developers.openai.com/api/docs/models), [Anthropic](https://platform.claude.com/docs/en/models/overview), [OpenRouter structured outputs](https://openrouter.ai/docs/guides/features/structured-outputs).

For the live release, apply migration 002 and refresh the grants before enabling the model. Allow outbound HTTPS to your selected provider. A model-enabled process checks its live table permissions during startup. Set the gateway's request limit to 32 KiB and upstream read timeout to 60 seconds using the supplied location. The existing rehearsal schema marker stays compatible with the previous service image.

```sh
psql --set=ON_ERROR_STOP=on --file=grants.sql
docker compose up -d payments
docker compose exec payments /payments healthcheck
```

Install the gateway location inside your HTTPS server after replacing both occurrences of `finance.example.invalid` with your payments hostname and validate Nginx before reloading it. The public path prefix is `/financepro-api/v1`. The gateway forwards requests to the internal `financepro-payments:8080` service. [Gateway location](nginx/locations.conf)

| Setting | Value or purpose |
| --- | --- |
| `DATABASE_URL` | Required PostgreSQL DSN for the selected operation. |
| `FINANCEPRO_PERSONAL_OWNER_EMAIL` | Required verified Google email matching the Auth hooks and Android settings. |
| `FINANCEPRO_BACKUP_KEY` | Persistent Base64-encoded 32-byte secret for backup, queue and provider storage. Preserve it on upgrades. |
| `OPENAI_API_KEY`, `FINANCEPRO_OPENAI_OWNER_ID` | Optional server-managed OpenAI credential. To retain this feature on upgrade, explicitly bind the key to the owner's Auth user UUID. Without that ID the runtime ignores the environment key. Keys saved in the app remain scoped to their owner. |
| `AUTH_ISSUER` | Required. Match the exact Auth issuer, e.g. `https://finance.example.invalid/financepro-auth/v1`. |
| `AUTH_USER_URL` | Defaults to the issuer plus `/user`. Configure only the trusted personal Auth endpoint. |
| `LISTEN_ADDR` | Defaults to `:8080` inside the container. |
| `ALLOW_LOOPBACK_TEST_AUTH` | The local test harness uses `1` to permit its HTTP loopback Auth stub. Leave unset on the VPS. |
| `FINANCEPRO_PAYMENTS_IMAGE` | Compose image tag. Default is `financepro-personal-payments:local`. Use the same tag when running the migration. |
| `FINANCEPRO_PERSONAL_PAYMENTS_URL` | Legacy Android setting. Current Android builds ignore it. |

**Replacing a phone.** Signing out preserves the device credential. Reinstalling or clearing app storage can lose the credential and local budget. When the owner requests replacement, retire the old device's access, verify the owner and installation IDs, and check for pending sample work. The database administrator can then remove just that installation binding. Its rehearsal jobs and receipts cascade. Register the replacement phone from the signed-in app. Only the credential digest is stored on the server.

## Verification

### Live payment model comparison

On 25 November 2026, GPT-6.2 Sol with medium reasoning and GPT-6 Luna with low reasoning each returned all 19 expected decisions across three synthetic batches. The cases included a refund, duplicate notices, separate purchases at the same price and an ambiguous transfer. The test also checked the decisions after the service applied its accounting rules.

| Events / prior entries | Sol input tokens | Sol output tokens | Sol response time | Estimated cost per call |
| --- | ---: | ---: | ---: | ---: |
| 1 / 32 | 1,570 | 77 | 3.1 s | $0.00391 |
| 8 / 1 | 957 | 267 | 3.9 s | $0.00458 |
| 12 / 32 | 2,257 | 432 | 5.9 s | $0.00883 |

Costs use the observed token counts and standard short-context prices before credits. Ten comparable calls per day for 30 days would cost about $1.17–$2.65. To repeat the comparison, supply the operator credential to the test process, set `FINANCEPRO_COMPARE_SYNTHETIC_MODELS=1` and run `go test -count=1 -v -run '^TestCompareLiveModels$' .`. It sends six paid synthetic requests. [GPT-6.2 Sol prices](https://developers.openai.com/api/docs/models/gpt-6.2-sol)

The live HTTP and decision tests use synthetic signals and a local model stub. The PostgreSQL live integration test covers fenced completion, restart-safe replay, payload conflicts, the per-batch limit and the UTC daily quota under the limited runtime role. For an explicit one-call provider check, supply the operator's existing key to the test process, set `FINANCEPRO_RUN_SYNTHETIC_LIVE=1` and run `go test -count=1 -run '^TestLiveProviderSyntheticBatch$' .`. This fixed eight-event fixture exercises duplicate and distinct purchases, a salary, an own-account transfer, an authorization, a decline and a late SMS.

Run `go test ./...` and `go vet ./...` with Go 1.25 or newer. To include the PostgreSQL integration tests, set `FINANCEPRO_TEST_DATABASE_URL` to a **dedicated, disposable** PostgreSQL 17 database ending in `_test`. Set `FINANCEPRO_TEST_RUNTIME_DATABASE_URL` to exercise a limited role in the same database. Provision runtime permissions on the test schema and its rehearsal tables. Both tests run against the configured instance. The production grants file deliberately requires the production database name.

For an Android round trip, use a disposable test emulator with the personal debug application and its instrumentation APK installed. From the Android project root, build and install those APKs on the selected emulator, then run the harness. Replace `emulator-5554` with its actual serial. Go, Docker, Python, OpenSSL and ADB must be available on PATH.

```powershell
.\gradlew.bat :app:assemblePersonalDebug :app:assemblePersonalDebugAndroidTest
adb -s emulator-5554 install -r app/build/outputs/apk/personal/debug/app-personal-debug.apk
adb -s emulator-5554 install -r app/build/outputs/apk/androidTest/personal/debug/app-personal-debug-androidTest.apk
python server/personal-payments/integration/android_roundtrip.py emulator-5554
python server/personal-payments/integration/android_roundtrip.py emulator-5554 --manual
```

The first command exercises automatic entry. The `--manual` run inserts an expense while its decision is in flight and checks that the new decision attaches both sources to the same manual entry. Both runs interrupt delivery of the first successful applied receipt response after PostgreSQL accepts it, reopen the local ledger and verify that replay retains exactly one expense.

The harness starts a temporary PostgreSQL 17 container, a local owner-auth stub, the built Go executable and a temporary TLS gateway. It passes test credentials to the emulator and removes the test services when it exits. The separate live capture design covers source permissions, the production budget ledger, model integration and retention for financial content. [Android round-trip harness](integration/android_roundtrip.py)
