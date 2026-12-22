# FinancePro development guidelines

These instructions apply to the Android project in this directory. FinancePro uses Kotlin, Jetpack Compose, Material 3, and a minimum SDK of 28. The public application ID is `com.financepro.budget`. The personal edition adds the `.personal` suffix. Keep shared code in `src/main` and edition-specific code and permissions in the matching flavor source set.

Read [CLEAN_CODE.md](CLEAN_CODE.md) for modularity, code size targets, and detailed commenting guidance.

## Language and naming

- Write code identifiers, scripts, comments, KDoc, tests, and developer documentation in English.
- Use descriptive names. Use PascalCase for types and screen composables, lowerCamelCase for functions and properties, and lowercase snake_case for Android resource keys.
- Name boolean properties and parameters so their conditions read clearly, such as `isSelected` and `hasAttachments`. Name user actions with verbs, such as `saveTransaction`.
- Use standard Kotlin formatting with four spaces per indentation level. Follow the project's existing formatting and keep the diff focused.

## Kotlin and Compose

- Use immutable data for screen state and expose explicit callbacks for user actions. Keep state near its owner and use lifecycle-aware collection when observing flows in Compose.
- Keep persistence, notification processing, and calculations outside composables. Keep disk I/O off the main thread and perform operation-level validation before saving.
- Reuse the theme, typography, shared components, and existing business rules. Use Material theme tokens for colors and typography, and use stable item IDs as lazy-list keys.
- Use labeled dialogs or sheets for longer choices such as currencies, categories, and debt records. Use direct controls for short choices and platform pickers for dates, times, and files.
- Verify layouts with system bars, the keyboard, larger text, light and dark themes, and right-to-left text where relevant. Give icon-only actions localized accessibility labels.
- Declare dependencies through `gradle/libs.versions.toml` and use the Gradle wrapper. Keep existing project settings unless a change requires updating them.

## Comments and documentation

- Prefer clear names and small functions. Write a comment when the reason for a decision, a domain rule, or a platform constraint would otherwise be hard to infer.
- Use KDoc for reusable APIs with a non-obvious contract. Document important inputs, side effects, units, or failure behavior where they matter.
- Update or remove comments when their code changes. Give TODOs enough context to identify the remaining work.
- Update the README when behavior changes.

## Localization

- Keep the canonical English UI text in `app/src/main/res/values/strings.xml`. Use string resources for labels, actions, errors, hints, and accessibility descriptions.
- Update all eight locales in the same change for any new or revised UI text. The locales are English, Turkish, Spanish, Brazilian Portuguese, German, French, Indonesian, and Arabic.
- Keep resource keys, format argument positions, and argument types consistent across languages. Use localized formats for dates, times, numbers, and amounts.
- Keep category identifiers and other stored values independent of the displayed language. Reuse the established resource keys when porting the HTML mock.

## Data and privacy

- Keep the public budget and its attachments on the device. Both editions use one personal budget.
- The Google-authenticated personal edition backs up committed budget records, settings, AI reconciliation receipts and referenced attachments to the owner's VPS. Keep backup requests separate from all model input. Exclude raw notification previews, unsent signals, credentials and device permissions. Publish a new snapshot only after all chunks validate; protect concurrent edits during restore.
- In the public app, treat notification-derived amounts as suggestions and require confirmation before creating a transaction.
- In the personal edition, source toggles start off. Payment-related SMS and selected bank notifications carry masked wording to the owner's Go service and the model provider selected in More. Test a new provider using fictional input before activation. Keep provider keys out of the APK, budgets, logs, and responses. Keep security messages, account identifiers, private notes and attachments outside model requests. Interpret merchant, direction, amount and category with the model. Validate the result, preserve owner edits and commit ledger entries with their receipts. Use fictional data in tests and keep message content out of logs. See [the live capture contract](server/personal-payments/README.md).
- Store money as integer minor units with its ISO currency code. Use that currency's fraction digits and calculate totals separately per currency.
- Preserve existing records when changing storage. Keep related writes consistent and handle retries without creating duplicate records.
- Keep financial amounts, notification contents, attachments, and personal notes out of logs, analytics, and advertising requests. Use synthetic data for previews and tests.

## Commits

- Use one commit per coherent change. Split unrelated work by purpose and review the staged diff before committing.
- Write short, descriptive English subjects in the form `type: summary`. Use `feat` for features, `fix` for bug fixes, `refactor` for behavior-preserving changes, `docs` for documentation, `test` for test-only changes, `build` for build changes, and `chore` for maintenance.
- Commit prerequisites before their dependents. Keep each commit reviewable and keep the project buildable at each step. Include tests and resources in the same commit when the change needs them to remain complete.

## Source distribution

Keep credentials, private deployment notes, test outputs, user data and machine settings outside Git.
Only commit fictional example configuration. Review outgoing files and commit identity for personal data.

## Verification

- From the project root on Windows, build both debug editions with `.\gradlew.bat :app:assemblePublicDebug :app:assemblePersonalDebug`. Run both unit test tasks with `.\gradlew.bat :app:testPublicDebugUnitTest :app:testPersonalDebugUnitTest`.
- Exercise the affected flow on an emulator or device for UI and platform changes. Add targeted coverage for regressions that existing tests would miss.
- Report the checks performed and any behavior that could not be verified.
