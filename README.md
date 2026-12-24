# FinancePro

FinancePro is an Android app for a single personal budget. It uses Kotlin, Jetpack Compose, Material 3, and a local SQLite database. Android 9 and later are supported.

[Türkçe kullanım rehberi](KULLANIM.md) · [Data flows and privacy](PRIVACY.md) · [Security and safe testing](SECURITY.md)

## Terms, privacy and responsibility

| Topic | English | Türkçe |
| --- | --- | --- |
| Use, permissions and operator responsibilities | [Terms of use](TERMS.md) | [Kullanım koşulları](TERMS.tr.md) |
| Financial records, AI errors, warranties and liability | [Risks and disclaimer](DISCLAIMER.md) | [Riskler ve sorumluluk](DISCLAIMER.tr.md) |
| Deployment-specific privacy information | [KVKK notice template](KVKK.md) | [KVKK aydınlatma şablonu](KVKK.tr.md) |

The templates need the actual operator’s details and processing practices. Keep completed copies outside this public repository. The developer guides describe the code. They cannot establish compliance or collect consent for an installation.

## Choose an edition

Both editions open a local budget immediately. No login, backend, Google developer project, Gradle secrets or root configuration file is needed. This repository provides source only. The legacy code under `server/` is separate from the Android app. Neither build reads its settings or connects to it.

| Edition | Local budget and optional file backup | Tracking |
| --- | --- | --- |
| Personal (default) | Yes | Optional direct AI with one key. SMS and bank notifications start off. |
| Public | Yes | Manual review of selected notifications. No SMS or app Internet permission. |

Try **More → Sample data** first. Changes to the preview are discarded on exit. For a persistent test, leave sample mode and enter a fictional coffee purchase.

> [!WARNING]
> The backup file is readable by anyone with access to it. Keep it private. Automatic SMS tracking can send new messages from **any sender**, even without an amount. Filtering can miss private data and codes. Leave SMS off if you only want selected notifications. [Check the data flow](PRIVACY.md#one-automatic-payment-from-phone-to-ledger).

## Run locally

Use Android SDK Platform 37.0 and the Gradle wrapper. The [Gradle daemon configuration](gradle/gradle-daemon-jvm.properties) requests JDK 25.

Open this directory in Android Studio. Under **Build Variants**, select **personalDebug** for optional AI or **publicDebug** for manual review. Public keeps com.financepro.budget. Personal uses com.financepro.budget.personal.local so an older authenticated installation retains its private data, permissions and queue. There is no automatic migration from the old server. Keep your old installation until you have verified your records.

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

## Google Drive or local storage

1. Do nothing to keep the budget in private app storage. Clearing app data or uninstalling can erase the only copy.
2. For optional backup, open **More → Storage and backup → Create backup**. In the Android file picker, open the location menu and select **Google Drive**, your account and a private folder. Save **FinancePro.fbp** once. To keep an independent local file instead, choose a device folder.
3. Drive must be installed, signed in and available in the picker with persistent read/write access. Android grants access to the chosen document. FinancePro does not request broad Drive access or handle a Google token. If the provider cannot persist or reopen the file, keep the local budget and choose a compatible destination.
4. Changes schedule a file update. Opening the app checks for missed local changes. **Back up now** checks the selected file. A verified timestamp means the document provider returned the expected bytes. Verify the upload in Drive separately before removing the original device.
5. **Stop backup and keep file** detaches the document. To recover on this or a new phone, choose **Restore from file**, confirm replacement and select a trusted file. A restore replaces the local budget, stops personal capture, clears pending automatic messages and leaves automatic backup off. Create a new backup to resume. Check source selections and permissions.

This is a single-device snapshot, without merge or continuous cross-device sync. The app checks for changes to the destination before overwriting it. A provider write can still be interrupted or race another writer. Keep an independent copy. The limit is 512 MiB including attachments with a 16 MiB index. See [included and excluded data](PRIVACY.md).

## Personal features

- **More → AI connection** supports OpenAI, Anthropic or OpenRouter. Select one provider, accept the first model or select another, and enter your own API key. **Test and use** sends a fictional payment directly to the provider. Usage and retries may cost money. Availability depends on the account and model. Success saves one encrypted credential on the device. Replacing or deleting the key stops tracking and clears queued messages. Changing models at the same provider can reuse its key.
- **More → SMS and notification permissions** controls the two sources separately. Review the warning before granting access. Select bank apps for notifications. Check automatic entries against bank records. **Possible names** groups merchants for corrections.
- **More → Payment test** exercises a fictional coffee purchase and duplicate handling locally in a separate ledger, without a model request.

## Local data and previews

Open a separate preview budget from the empty home screen or **More → Sample data**. It contains 90 days of income and expenses in TRY, USD, and EUR, with sample documents, saved people and organizations, recurring plans, open and settled debts, and a simulated notification inbox. You can review notices and save or edit records in the preview. Preview edits survive rotation. They reset when you leave sample mode or the app process ends. Tap the sample label in the header or the switch in More to return to your personal budget. The real ledger and its transaction-list preferences are stored separately. The preview shows labeled ad placeholders.

See [AGENTS.md](AGENTS.md) for development and commit conventions and [CLEAN_CODE.md](CLEAN_CODE.md) for implementation guidelines.
