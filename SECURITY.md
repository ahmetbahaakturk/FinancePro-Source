# Security and safe testing

## Reporting a problem

**Keep sensitive details out of public issues, discussions and pull requests.** If GitHub offers **Security → Report a vulnerability** for this repository, use that private form. Otherwise ask the maintainer for a private reporting channel without describing the vulnerability publicly. For an incident on a self-hosted instance, contact that instance’s operator directly.

Include the affected commit, edition, Android or server version, expected behavior and a minimal example using invented data. Leave out real messages, account names, server addresses, tokens, credentials, unredacted logs, APKs, screenshots of personal budgets and database exports.

If a credential may have leaked, revoke or rotate it at the issuer promptly. Review access and billing activity. Removing a file from the latest commit leaves earlier revisions intact. For a suspected backup-key exposure, restrict access and plan recovery and re-encryption before changing the key. Replacing it blindly can make existing backups unreadable.

For incident response and data handling, review the [operator responsibilities](TERMS.md#5-if-you-operate-a-server). A security report to a maintainer does not replace any notification the operator may be required to make.

## Keep configuration separate

| Location | Purpose | Keep private |
| --- | --- | --- |
| Root [`.env.example`](.env.example) → `.env` | Android personal build | Two HTTPS base URLs and the verified owner email. The APK contains the URLs and an email digest that can be guessed by testing candidate addresses. |
| [Auth template](server/personal-auth/.env.example) → `server/personal-auth/.env` | Auth service | Database credentials, JWT signing secret and Google OAuth configuration |
| [Payments template](server/personal-payments/runtime.env.example) → `server/personal-payments/runtime.env` | Payments service | Restricted database login, matching Auth issuer, owner email and persistent encryption key |
| `server/personal-payments/migration.env` | Schema changes only | Schema owner database credentials |
| **More → App settings → AI connection** | Per-owner provider setup | Use your own provider key on a server you control. Keep it out of Android build settings. |

Use a separate installation and database for a different owner. Rebuilding over an existing installation can carry over its budget, queued data or sign-in state. Verify the intended hosts and owner before first sign-in. Keep the database and service ports private, restrict gateway hosts, and use HTTPS. Keep request bodies, authorization headers, OAuth callbacks and installation secrets out of logs, crash reports and proxy diagnostics.

## Test without real data

1. Use a fresh checkout and a disposable emulator. Leave the root `.env` absent and check that no Gradle property or environment variable supplies personal settings.
2. Run the [debug builds and unit tests](README.md#run-locally). The public edition should open a local budget. The unconfigured personal edition should display **The sign-in service is not configured.** Neither test needs real SMS or a provider account.
3. Use **More → Sample data** in public for an offline walkthrough. For a server round trip, use isolated test infrastructure and the [fictional payment exercise](server/personal-payments/README.md). Never sign in to a personal production budget for a rehearsal.
4. Keep live provider tests disabled unless you intend to send a paid request. Use only disposable databases for integration tests. The owner backup smoke test reads and syncs the signed-in budget. Do not enable it for routine verification.

## Before sharing source

Check the staged changes, commit author, every revision, branches, tags and release files. These commands help spot mistakes in a local checkout. Inspect their output privately.

```sh
git status --short
git check-ignore .env local.properties server/personal-auth/.env server/personal-payments/runtime.env server/personal-payments/migration.env
git diff --cached --name-only
git ls-files -- '*.env' 'local.properties' '*.jks' '*.keystore' '*.db' '*.apk' '*.aab'
git log --all --format='%h %an <%ae> %s'
```

The ignore check should list all five paths. The tracked-file check should be empty. These checks cannot detect secrets inside ordinary source files or earlier commits. Review history separately and scan for credentials and private identifiers. Share only reviewed tracked content. A ZIP of the working directory can include ignored files, caches, local configuration and signed builds.

See [data flows and retention](PRIVACY.md) and [backup recovery](server/personal-payments/BACKUP_OPERATIONS.md).
