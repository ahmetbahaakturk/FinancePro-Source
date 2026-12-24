# FinancePro data flows and privacy

[User guide in Turkish](KULLANIM.md) · [Build and setup](README.md) · [Security guidance](SECURITY.md)

This document describes the source in this repository. A person who builds the app chooses the servers. A person who operates those servers controls their configuration, access policies, logs and backups. The repository supplies no hosted FinancePro service or shared provider account. Check the build and deployment you actually use.

## What leaves the phone?

| Action | Destination | What happens |
| --- | --- | --- |
| Use the public edition | Local app storage | The app has no Internet permission. Entries, notes and imported attachments stay in its local budget. Android automatic backup is disabled in both editions. |
| Grant notification access | Local review inbox | Android can deliver notifications from many apps. FinancePro checks the selected packages before reading the text for review. A preview can contain the original wording. Saving an entry creates a budget record. Personal sync can then back up that record. |
| Build personal without complete settings | No configured service | Sign-in stays unavailable. The app skips remote work, including previously scheduled uploads. |
| Sign in to a configured personal build | Google and the configured Auth service | The browser handles Google sign-in. Auth checks the verified owner and issues a session. The payments service verifies the bearer token with Auth and checks the installation credentials. |
| Open or edit the signed-in personal budget | The configured payments service and its database | Automatic sync includes transactions, debts, plans, saved names, settings, AI reconciliation records, notes and referenced attachments. Raw inbox previews, the unsent queue, credentials and Android grants are excluded from the snapshot. |
| Run **Payment test** | The configured payments service | A named fictional fixture exercises delivery and duplicate handling. It uses a separate sample ledger and makes no model call. |
| Test an AI connection | The payments service and the chosen provider | The server uses the supplied key to test a fictional purchase. A successful test activates the connection. Model tests and calls may incur charges. |
| Enable SMS or automatic bank notifications | The payments service, then the active AI provider | The phone queues filtered text and context. The server can accept messages even while no model key is available. See below before enabling either source. |

The app stores its working database and imported files in private Android app storage. Protect the device and its unlock credentials. Files opened in other apps and original files selected for import can have independent copies.

## One automatic payment, from phone to ledger

1. **Capture.** SMS and bank notifications start off independently. SMS covers new deliveries from any sender, including messages without amounts. It does not scan the old inbox. Automatic notification capture uses selected apps and excludes recognized messaging sources.
2. **Filter.** The phone skips recognized security messages, replaces recognized links and account numbers, and substitutes references for some other numbers. **Names, payment amounts, private conversations and unrecognized codes may survive.** Keep SMS off if you only want selected app notifications.
3. **Upload.** The phone sends masked text, event IDs, timestamps, source hashes and channel information over HTTPS to the configured server. Context may include up to 32 merchant aliases and up to 12 nearby automatic transactions with amounts, currencies, merchant names, directions and times.
4. **Interpret.** The server sends numbered messages, channel and time, merchant rules, category options and recent transaction context to the active provider. It removes prior record IDs before this call. It does not include the budget archive, attached files or transaction notes in this request. A provider such as OpenRouter may route requests onward. Check provider terms, retention, locations and billing before activating a connection.
5. **Reconcile.** The server validates the result. The phone applies accepted decisions and saves receipts for replay. A duplicate may be linked to an earlier payment. Review automatic entries against your own records. Incorrect matches and omissions are possible.

The service encrypts backup content, pending message payloads and saved provider keys at rest. **The server can read this data during processing.** Whoever controls its runtime and keys is in a position to access it. Keep the persistent encryption key separately protected. See [backup recovery](server/personal-payments/BACKUP_OPERATIONS.md).

## Retention and deletion

| Control | What remains |
| --- | --- |
| Turn off a tracking source | The app drops that source’s pending local events. Requests already in flight and work accepted by the server can still finish. Manual notification review can continue while Android access and an app selection remain. |
| Revoke Android access | Future access through that permission stops. Existing previews, posted transactions, remote jobs and backups can remain. Review or dismiss saved previews separately. |
| Change AI provider or enter a key later | Pending jobs can run using the connection active at processing time. Unprocessed server messages have no automatic age limit. The server clears pending input when it saves a validated decision. Encrypted results and receipts remain available for recovery. |
| Delete an entry | Once the change syncs, the latest budget reflects it. Unreferenced server chunks become eligible for cleanup after 24 hours on a subsequent upload. Independent database backups may retain older copies. |
| Sign out | The app clears the local session, capture switches and local pending events. Local budget records, the installation binding, server data and provider credentials can remain. |
| Clear app storage or uninstall | Local records and unsynced changes can be lost. A subsequent sign-in can restore a confirmed personal backup. The public edition has no server recovery. |

For complete removal, stop capture, check for pending work and decide which records to preserve before clearing the device. Revoke the provider credential at its issuer. The server operator must separately address the Auth identity, active sessions, installation records, queued work, results, provider settings, budget snapshots, logs and backup copies. Review provider-side deletion options separately. The app has no single action that erases all these locations.

## Before processing other people's data

See the [operator responsibilities](TERMS.md#5-if-you-operate-a-server) and the KVKK templates in [English](KVKK.md) and [Turkish](KVKK.tr.md). Prepare a separate notice for the actual installation. Publishing this repository does not deliver a notice to a person named in a message or document.

A device permission describes what Android lets the app access. It does not establish permission to process or transfer someone else's data. A single-owner budget can contain names, messages, debts and documents about other people.

For a deployment subject to Türkiye’s KVKK, assess the purpose, applicable processing conditions, necessary fields, recipients, retention, security, deletion and how people can exercise their rights. Check where the host, backups, identity service, AI provider and any onward providers process data. Review any applicable international transfer requirements before sending real data. Provide deployment-specific information and contact details where required.

This technical guide cannot certify KVKK compliance or serve as a complete notice for every deployment. Consult the Turkish Personal Data Protection Authority’s [guidance on informing individuals](https://kvkk.gov.tr/SharedFolderServer/CMSFiles/bff28bcd-c557-4f81-a577-0db565b2687e.PDF) and [guidance on transfers abroad](https://www.kvkk.gov.tr/Icerik/8143/Kisisel-Verilerin-Yurt-Disina-Aktarilmasi-Rehberi).

## Check the implementation

- [Build settings](app/build.gradle.kts) and [personal service gate](app/src/personal/java/com/finanstakip/app/auth/PersonalServices.kt)
- [Notification listener](app/src/main/java/com/finanstakip/app/notifications/BankNotificationListener.kt), [SMS receiver](app/src/personal/java/com/finanstakip/app/capture/BankSmsReceiver.kt) and [message filtering](app/src/personal/java/com/finanstakip/app/capture/PaymentMessage.kt)
- [Phone request fields](app/src/personal/java/com/finanstakip/app/capture/MessageDelivery.kt), [server queue](server/personal-payments/message_outbox.go) and [model input](server/personal-payments/message_model.go)
- [Budget table selection](app/src/personal/java/com/finanstakip/app/core/BudgetBackupTables.kt) and [server storage](server/personal-payments/backup_store.go)
