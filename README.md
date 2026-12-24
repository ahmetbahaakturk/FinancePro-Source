# FinancePro

FinancePro is an Android app for a single personal budget. It uses Kotlin, Jetpack Compose, Material 3, and a local SQLite database. Android 9 and later are supported.

[Türkçe kullanım rehberi](KULLANIM.md) · [Data flows and privacy](PRIVACY.md) · [Security and safe testing](SECURITY.md)

## Terms, privacy and responsibility

| Topic | English | Türkçe |
| --- | --- | --- |
| Use and responsibilities when running your own server | [Terms of use](TERMS.md) | [Kullanım koşulları](TERMS.tr.md) |
| Financial records, AI errors, warranties and liability | [Risks and disclaimer](DISCLAIMER.md) | [Riskler ve sorumluluk](DISCLAIMER.tr.md) |
| Deployment-specific privacy information | [KVKK notice template](KVKK.md) | [KVKK aydınlatma şablonu](KVKK.tr.md) |

The templates need the actual operator’s details and processing practices. Keep completed copies outside this public repository. The developer guides describe the code. They cannot establish compliance or collect consent for an installation.

## Choose an edition

| If you want to… | Start with | What to expect |
| --- | --- | --- |
| Keep your budget on this phone | `publicDebug` | No account or Internet permission. You can review selected notifications and confirm each entry. Removing app data can permanently erase the budget. |
| Sync to your own server | `personalDebug` | [Configure your services](#self-hosting-the-personal-edition) and sign in with the allowed Google account. Backup starts on sign-in, including notes and attachments. |
| Record transactions automatically | Configured personal edition | Connect your own AI account, then enable only the sources you want. Model calls can cost money. Verify automatic entries against your bank records. |

**Try it locally first.** Build the public edition, open **More → Sample data** and add a fictional expense. View it under **Transactions** and check the chart for the same currency. Leaving the preview discards the change. No notification or SMS permission is needed.

> [!WARNING]
> SMS tracking can forward private messages from any sender, even without an amount. Filtering can miss personal details and security codes. For selected app notifications alone, leave SMS off. Turning off tracking cannot recall messages already accepted by a server. [Review the data flow before enabling capture](PRIVACY.md#one-automatic-payment-from-phone-to-ledger).

This repository supplies source code. It includes no hosted service, shared provider credentials or preconfigured APK. Build personal from reviewed source. Whoever configures a personal APK chooses where it sends data.

## Run locally

Use Android SDK Platform 37.0 and the Gradle wrapper. The [Gradle daemon configuration](gradle/gradle-daemon-jvm.properties) requests JDK 25.

Open this directory in Android Studio and choose an edition under **Build Variants**. The default `publicDebug` variant keeps the Play application ID `com.financepro.budget`. Select `personalDebug` for the separately installable `com.financepro.budget.personal`. Each edition has its own launcher entry, local budget, notification grants and attachment provider.

From PowerShell, build and test both editions with the Gradle wrapper.

```powershell
.\gradlew.bat :app:assemblePublicDebug :app:assemblePersonalDebug
.\gradlew.bat :app:testPublicDebugUnitTest :app:testPersonalDebugUnitTest
```

For an optimized build use `:app:assemblePublicRelease` or `:app:assemblePersonalRelease`. For Google Play use `:app:bundlePublicRelease`. Sign updates with the certificate of the installed edition.

## App flows

Tap the FinancePro icon in the main header to open the side menu. Choose Home, Transactions, Add transaction, Notifications, or More. The menu highlights the current destination and shows the pending notification count. Switching destinations preserves an unfinished transaction. Contextual editors retain their back action, and Save stays above the keyboard.

FinancePro uses the Graphite and Cobalt light and dark themes. The navigation drawer uses a rectangular selection, and cards and controls use small corner radii. Date and time each have a full-width touch target within their half of the entry row. The primary action is cobalt. Amounts include a sign and use green for money in and red for money out. Selection, input focus, and validation have distinct visual states. New budgets start in a supported device language and use the local currency until a budget currency is available.

- **Home** offers a first transaction or a sample budget on an empty ledger. Populated budgets start with cash flow, category breakdown, and the monthly fixed budget. Tap a chart tab or swipe to switch views. The tab underline follows the drag in both reading directions. Select a day or one or more categories to narrow the transaction list. The monthly chart also offers a calendar for choosing a day precisely. The currency in the header applies to all charts and history.
- **Transactions** groups entries by date and supports search by name or description together with date, amount, type, category, and attachment filters. An empty search offers a single action to clear restrictions within the current currency. Date and amount ranges are checked before applying. Full-width dividers separate entries within each group on Home and in Transactions. Preview the list appearance before applying changes. Open any entry for details, file previews, or editing. On Home and in Transactions, swipe a row all the way left to delete it. Tap **Undo** in the brief bottom message to restore the entry and its attachments. A short left swipe still reveals **Delete**. Removing a debt repayment restores that amount to the outstanding balance. Income and expense entries without a chosen category use **Other**, including previously uncategorized entries.
- **Add** starts in Expense and the selected budget currency. Enter the amount, then tap a frequent counterparty to fill in its name and category together. Up to three shortcuts are ranked from local history for the current transaction type, with compatible saved contacts filling unused slots. You can also type a name, browse saved contacts, or change the category in the icon sheet. The amount and currency stay independent of the shortcut. Date, time, notes, and attachments are directly editable, and Save stays above the keyboard. The Debt tab lists open records for payment or collection in each record’s currency. Creating a debt from this tab returns to the same draft with the new record selected. After saving, the confirmation opens the exact entry.
- Currency pickers for entries, debts, and recurring plans put the current and previously used currencies first. Search the full list by name, ISO code, or symbol.
- **Debts and receivables** shows open balances in compact rows. Open a row for its payment history or to record a full or partial settlement. The clock opens settled records, ordered by closing date.
- **Recurring income and expenses** keeps separate Income and Expense tabs. Tap a plan to edit its monthly details or end its schedule. Ending a schedule preserves previously recorded transactions.
- **Notifications** opens the local review inbox. Select source apps from the installed-app list and enable Android notification access. The public edition suggests an amount for manual review. The personal edition uses this inbox while automatic bank notification tracking is off. Enabling tracking routes selected notifications directly to the live capture flow. Search and select multiple apps before applying. Ignoring a notice offers a time-limited Undo that survives rotation. Removing a source with pending notices asks for confirmation.
- **More** groups budget tools and settings. Search saved people and organizations to edit their category or name. Choose among eight languages, including right-to-left Arabic.

The debt, recurring-plan, and saved-contact editors ask before discarding edits. Open date and time pickers can restore a tentative selection after rotation. If the local database cannot be read at startup, the app offers a retry.

## Self-hosting the personal edition

A fresh checkout builds both editions without credentials. Public works locally. Personal shows the unconfigured sign-in screen and skips remote work, including previously scheduled jobs, until all three settings are valid. Each installation is for one owner on their own server.

1. Follow the [Auth setup](server/personal-auth/README.md) with your Google OAuth web client and verified Google email. Use the same HTTPS Auth base for `FINANCEPRO_AUTH_PUBLIC_URL` and the payment service's `AUTH_ISSUER`. Set `FINANCEPRO_PERSONAL_OWNER_EMAIL` in the payments service’s private `runtime.env`. Replace the example hosts in both Nginx templates, including the backup location.
2. Follow the [payments setup](server/personal-payments/README.md) for PostgreSQL, migrations and grants. For backups, message delivery and provider settings, supply `FINANCEPRO_BACKUP_KEY` on the server only. Generate 32 random bytes encoded as standard Base64 for a new database. Preserve the existing key for upgrades and [recovery](server/personal-payments/BACKUP_OPERATIONS.md).
3. Copy [`.env.example`](.env.example) to the ignored root `.env` and replace the fictional values below. Use unquoted values. See [where each credential belongs](SECURITY.md#keep-configuration-separate).

```properties
FINANCEPRO_PERSONAL_AUTH_URL=https://finance.example.invalid/financepro-auth/v1
FINANCEPRO_PERSONAL_PAYMENTS_URL=https://finance.example.invalid/financepro-api/v1
FINANCEPRO_PERSONAL_OWNER_EMAIL=owner@example.invalid
```

Gradle properties override matching environment variables. Supplying any of the three externally disables the `.env` fallback for the entire group. Use HTTPS bases without credentials, queries or fragments. A configured personal APK contains both addresses and a guessable email digest. Keep it private. Use a separate installation for a different owner or server to avoid reusing existing sessions, pending messages and budgets.

Rebuild `personalDebug` after changing the settings. Sign in and check **More → Budget sync** before adding real records. SMS and automatic notification capture start off. They can upload messages to the server before a provider key is configured. Pending messages can be processed later using the provider active at that time.

| Test | What it checks | Provider usage |
| --- | --- | --- |
| **More → Payment test** | Delivery and duplicate handling with a fictional coffee purchase in a separate sample ledger | No model call |
| **More → App settings → AI connection → Test and use** | A real request with a fictional purchase. Success activates the selected connection. | May incur charges on your provider account |

## Personal features

The personal APK opens the budget after Google sign-in. Its dedicated Auth service verifies the owner. Sign out in More. [Personal Google sign-in](server/personal-auth/README.md)

**Personal budget sync.** Each edit is saved on the phone. While the app is open, it checks the VPS on edits, resume and reconnection. Android also queues work that survives process restarts and reboots. A six-hour periodic check can pick up an interrupted save. Android controls background timing. Transactions, debts, recurring plans, saved people and organizations, preferences, AI booking receipts and referenced attachments are included. Unsent previews and the local delivery queue are excluded from budget snapshots.

Open **More → Budget sync** to see whether edits are waiting or the VPS has confirmed them. Reinstalling and signing in online with the same Google account restores the last confirmed snapshot to an empty installation. Independent edits on both sides prompt a choice before replacement. Local edits awaiting upload are recoverable only from the old installation. Grant SMS and notification access again when needed. The archive limit is 512 MiB including attachments, with a 16 MiB index limit. Recovery after loss of the VPS itself requires a separate backup of its database and encryption key.

The personal edition includes **More → Payment test → Run payment test**. The rehearsal uses your configured payments service. Two fictional sources produce one TRY 150.00 coffee expense in a dedicated local sample database. Repeating the delivery reuses the same receipt. The rehearsal uses its own PostgreSQL tables and a fixed response. [Payment service and test instructions](server/personal-payments/README.md)

**Possible names.** On the personal home screen, open **Possible names** to review merchants from automatically booked transactions. Each entry shows the direction and the number of matching transactions across currencies. Choose a display name and category to update those entries together and reuse the choice for future matches. A fully reviewed list disappears from Home.

**Personal automatic tracking.** Open **More → SMS and notification permissions** to see Android access for each source. Turn on the SMS or bank notification switch. If access is missing, the switch opens the Android permission prompt or settings. A grant completes that switch automatically. Cancelling keeps it off. The bank app list is available below the switches. Open **More → App settings → AI connection** for the masked **My connections** card. **Change model** tests the selected model with the saved credential. **Switch provider** opens separate setup for OpenAI, Anthropic or OpenRouter. Model rows compare estimated USD cost per 100 requests. The owner’s VPS sends masked payment wording to the selected model, which interprets the outcome, merchant, value, currency and category. Confirmed payments post automatically with an AI icon. Editing an AI transaction’s merchant or category teaches later matching transactions. Identified own-account transfers stay neutral. The first eligible event starts a five-minute target, subject to Android scheduling and connectivity. New SMS are eligible even without a printed amount. The phone keeps them until durable server acceptance and continues uploading while the model is offline. Once the VPS accepts a batch, it keeps the masked input encrypted and retries independently while the phone is offline. It removes pending input when it saves the validated result. A signed-in replacement phone resumes the ordered result feed after budget restore. More shows the phone queue and last server count. [Service guide](server/personal-payments/README.md)

## Local data and previews

The working database and imported attachments are stored in private app storage. The personal edition uses its network permission for sign-in, budget backup, the optional payment test and opt-in automatic tracking. Model requests can contain payment wording, merchant aliases and bounded recent movement context. The phone filters recognized security messages and masks matching account numbers and links before queuing. The separate VPS budget archive includes saved entries, their notes and attachments. The public edition uses a local budget without an account. Manually reviewed notifications are removed from the inbox when reviewed, dismissed or excluded from tracking.

Open a separate preview budget from the empty home screen or **More → Sample data**. It contains 90 days of income and expenses in TRY, USD, and EUR, with sample documents, saved people and organizations, recurring plans, open and settled debts, and a simulated notification inbox. You can review notices and save or edit records in the preview. Preview edits survive rotation. They reset when you leave sample mode or the app process ends. Tap the sample label in the header or the switch in More to return to your personal budget. The real ledger and its transaction-list preferences are stored separately. The preview shows labeled ad placeholders.

See [AGENTS.md](AGENTS.md) for development and commit conventions and [CLEAN_CODE.md](CLEAN_CODE.md) for implementation guidelines.
