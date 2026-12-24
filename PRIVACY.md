# FinancePro data flows and privacy

[Usage](README.md) · [Türkçe](KULLANIM.md) · [Security](SECURITY.md)

## What leaves the phone?

Both Android editions open without a login. The working budget and imported attachments live in private app storage. Android automatic app backups are disabled. Neither edition connects to a FinancePro server. The separate legacy server code has no Android client in this version.

| Action | Data and destination |
| --- | --- |
| Manual budgeting or notification review | Local entries, files and selected notification previews. Android notification access can be broader than the selected app list. |
| Create backup | Both editions can write one **unencrypted** document through the Android picker. Google Drive or another cloud document provider can upload it using its own account and permissions, even when FinancePro lacks Internet permission. Only select a private location. |
| Restore | Reads the chosen document into private temporary storage and replaces the budget after validation. It does not link the input file. A checksum can detect corruption but cannot authenticate the author. |
| Personal payment rehearsal | Two fictional events and a separate local example ledger. |
| Personal AI test | The selected provider receives a credential for authentication, model choice and a fictional payment. A routing provider can involve downstream inference services. |
| Automatic tracking | Only after key setup and source selection. See below. |

The backup includes transactions, notes, debts, plans, saved names, preferences including tracked apps, AI reconciliation receipts and referenced attachments. It excludes notification previews, pending automatic messages, the API key, the backup grant and Android permission grants. Review selected apps after restoring, especially on a device with existing notification access.

## One automatic payment, from phone to ledger

1. Personal checks the source switch, Android permission and, for notifications, selected app. **SMS can include any sender and messages without amounts.** The filter skips recognized security messages and masks some numbers and links. Unrecognized names, private messages, identifiers and security codes can remain.
2. The phone queues filtered wording privately. A batch normally becomes eligible within five minutes or on foreground entry. Android scheduling and network access affect delivery.
3. The phone sends filtered text, time, channel, merchant aliases and nearby automatic payments to the selected provider over HTTPS. The request excludes event IDs, sender hashes, private notes, files and the budget archive. OpenRouter may forward it. Provider policies determine handling and retention.
4. The app checks the reply against the submitted messages, allowed categories, known aliases and earlier payments. Valid entries and reconciliation receipts are committed locally. Verify automatic amounts, direction and categories manually. Network retries can incur additional charges.

## Retention and deletion

- Uninstalling or clearing app storage may permanently erase local data. A backup is optional. Stopping backup leaves the selected document intact. Delete it separately, including cloud copies, version history and trash where applicable.
- Disable a source to discard its queued messages. Replacing or removing the key clears the automatic queue and stops tracking. Previously submitted requests cannot be recalled. Check external retention and deletion options with the provider.
- One active key is stored encrypted with an Android Keystore key. The app can use it while the device is running. Device compromise can expose credentials. Remove the key in **More → AI connection** and revoke it at the provider if needed. Use a dedicated, restricted key with spending limits.
- A restored budget replaces committed records. Personal capture stops. Check permissions and the local review inbox independently. Migration or removal of old server data is outside the Android app.

## Before processing other people's data

See the [operator responsibilities](TERMS.md#5-if-you-operate-a-server) and the KVKK templates in [English](KVKK.md) and [Turkish](KVKK.tr.md). Prepare a separate notice for the actual installation. Publishing this repository does not deliver a notice to a person named in a message or document.

A device permission describes what Android lets the app access. It does not establish permission to process or transfer someone else's data. A single-owner budget can contain names, messages, debts and documents about other people.

For a deployment subject to Türkiye’s KVKK, assess the purpose, applicable processing conditions, necessary fields, recipients, retention, security, deletion and how people can exercise their rights. Check where the host, backups, identity service, AI provider and any onward providers process data. Review any applicable international transfer requirements before sending real data. Provide deployment-specific information and contact details where required.

This technical guide cannot certify KVKK compliance or serve as a complete notice for every deployment. Consult the Turkish Personal Data Protection Authority’s [guidance on informing individuals](https://kvkk.gov.tr/SharedFolderServer/CMSFiles/bff28bcd-c557-4f81-a577-0db565b2687e.PDF) and [guidance on transfers abroad](https://www.kvkk.gov.tr/Icerik/8143/Kisisel-Verilerin-Yurt-Disina-Aktarilmasi-Rehberi).

## Check the implementation

- [File backup](app/src/main/java/com/finanstakip/app/backup/BackupManager.kt) and [budget tables](app/src/main/java/com/finanstakip/app/core/BudgetBackupTables.kt)
- [Filtering](app/src/personal/java/com/finanstakip/app/capture/PaymentMessage.kt), [provider fields](app/src/personal/java/com/finanstakip/app/providers/PaymentValidation.kt) and [network destinations](app/src/personal/java/com/finanstakip/app/providers/DirectProvider.kt)
- [Encrypted credential](app/src/personal/java/com/finanstakip/app/providers/DeviceKey.kt) and [capture permissions](app/src/personal/java/com/finanstakip/app/capture/LiveIntake.kt)
