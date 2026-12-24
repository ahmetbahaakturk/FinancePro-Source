# Security and safe testing

## Reporting a problem

**Keep sensitive details out of public issues, discussions and pull requests.** If GitHub offers **Security → Report a vulnerability** for this repository, use that private form. Otherwise ask the maintainer for a private reporting channel without describing the vulnerability publicly. For an incident on a self-hosted instance, contact that instance’s operator directly.

Include the affected commit, edition, Android or server version, expected behavior and a minimal example using invented data. Leave out real messages, account names, server addresses, tokens, credentials, unredacted logs, APKs, screenshots of personal budgets and database exports.

If a credential may have leaked, revoke or rotate it at the issuer promptly. Review access and billing activity. Removing a file from the latest commit leaves earlier revisions intact. For a suspected backup-key exposure, restrict access and plan recovery and re-encryption before changing the key. Replacing it blindly can make existing backups unreadable.

For incident response and data handling, review the [operator responsibilities](TERMS.md#5-if-you-operate-a-server). A security report to a maintainer does not replace any notification the operator may be required to make.

## Keep configuration separate

Android builds require no server addresses, Google project, owner email or provider key. Legacy server examples under the server directory are independent. Keep all local environment files private.

Only enter a dedicated restricted credential in **More → AI connection** on a trusted device. Never store it in Gradle, source, resources, logs or backups. The app encrypts it through Android Keystore. A compromised app or device can still use a stored key. Set a spending limit and revoke unused keys with the provider.

A backup is an unencrypted financial document. Avoid shared folders. Verify the selected Google account and cloud upload independently. Restore only your own trusted files. Maintain separate copies in case of interrupted writes.

## Test without real data

1. Run the [debug builds and unit tests](README.md#run-locally). Both editions should open a local budget immediately.
2. On an empty disposable emulator, create a backup in Downloads, change the theme, check the file update, stop backup, change the theme again and restore the file. Verify the theme returns and automatic backup stays off.
3. Run BudgetBackupTest on both editions and DirectProviderTest on personal. Only pass the instrumentation argument **isolated=true** on a dedicated blank emulator. The key test writes and removes a synthetic key and clears capture state. The test adapters use synthetic responses. The real **Test and use** button can incur charges.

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

See [data flows and retention](PRIVACY.md).
