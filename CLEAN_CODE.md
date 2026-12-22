# Clean code guidelines

Apply these guidelines to new Kotlin, Compose, and Gradle code in FinancePro. Use the closest existing pattern that fits the change. Keep refactors scoped to the behavior being changed so a reviewer can follow the diff.

## Module and package boundaries

- Group code by feature, such as transactions, debts, recurring plans, and notification review. Keep code used by one feature in that feature. Put code in a shared package once several features need the same behavior.
- Separate responsibilities within a feature. Composables render state and report actions. A ViewModel or state holder coordinates screen behavior. Domain functions apply business rules. Repositories and data sources handle storage and Android integration.
- Keep calculation and validation code independent of Compose and Android where practical. Pass in values such as a date or currency explicitly when they affect the result. A recurring schedule can then be tested using a fixed date.
- Keep platform details near their boundary. Translate database records and notification payloads before exposing them to UI code when their structure differs from what the feature needs.
- Start with packages in the existing `:app` module. Extract a Gradle module when it protects a real dependency boundary or serves multiple consumers. Keep dependencies directed toward stable rules and avoid circular dependencies.
- Prefer concrete code when one implementation is sufficient. Add interfaces and abstractions where they make a dependency replaceable or prevent duplication with an established shared contract.

## Size and complexity

These targets apply to handwritten code and prompt review when exceeded. Allow a longer block when separating it would make a single decision or flow harder to follow.

| Unit | Target | When to split |
| --- | --- | --- |
| Kotlin source line | Up to 120 characters | Wrap arguments, conditions, and call chains at their logical boundaries. |
| Function | Around 30 lines of implementation | Separate validation, transformation, or persistence when each step has a distinct responsibility. |
| Composable | Around 60 lines of UI implementation | Extract a named section, reusable row, or dialog with a clear state and callback contract. |
| Kotlin source file | Around 300 lines | Split by screen, data responsibility, or business rule when independent pieces evolve separately. |
| Control flow | At most two nested levels where practical | Use guard clauses for invalid input or extract a named decision when branches become hard to scan. |

- Keep a function at one level of abstraction. A save operation can read as validate, persist, and return a result, with the detailed operations defined at their natural boundaries.
- Keep helpers close to their caller and mark them private when they have a single owner. Extract a helper when its name clarifies a meaningful step or removes duplicated behavior.
- Give data classes and reusable components a descriptive name. For a function with several related inputs, consider a request type when it represents a real domain concept.
- Express mutually exclusive states with an enum or sealed type when several booleans would allow invalid combinations. Name amounts with their units, such as `amountInMinorUnits`.
- Use named constants for figures with a business meaning, such as a page size or attachment limit. Keep simple layout values near the UI that uses them.

## Compose and state

- Accept immutable display state and explicit event callbacks in screen content. Keep transient concerns such as opening a picker near the UI that owns them, and keep durable data in its existing persistence layer.
- Derive display values from a single source of truth. Store a selected currency code and derive its label, symbol, and filtered rows from that code.
- Keep database writes and other side effects outside the composable body. Apply collected state through the lifecycle and handle loading, empty, and error states where the flow can produce them.
- Use stable item identifiers in lazy lists. Keep resources, theme tokens, and localized accessibility labels in use when extracting reusable UI.
- Preserve edits and selections across navigation and recreation when the user expects to resume the same work.

## Data, errors, and side effects

- Validate user input at the boundary and apply domain constraints before persistence. Keep monetary amounts in integer minor units with their ISO currency code. Make currency and date assumptions explicit in any calculation.
- Perform dependent database writes together when a partial write would leave inconsistent state. For example, a debt payment record and its balance update belong to the same operation.
- Design retryable operations around a stable identity. A recurring plan occurrence can use the plan ID and due date to identify the same occurrence across retries.
- Handle expected failures close to the relevant operation. Return actionable failure information to the caller and show a localized message where the user can act on it. Preserve coroutine cancellation when catching exceptions.
- Keep pending Android permission requests, imports, and file results explicit. Preserve existing records and attachments when an operation is cancelled or fails.

## Comments and KDoc

Write comments and KDoc in English. Put a comment next to the rule or workaround it describes so it can be updated with the code.

- Use a short comment for one non-obvious fact. Use a detailed comment when correctness depends on several steps, a recovery path, a platform constraint, or a business rule that a reader could easily misinterpret.
- Explain the reason for the rule, when it applies, and what can break if it changes. For migrations and concurrency-sensitive writes, include the relevant ordering, failure behavior, or invariant.
- Use KDoc for reusable APIs with a contract that callers need to understand. Describe units, valid ranges, side effects, and expected failures as relevant. Use `@param`, `@return`, and `@throws` when they add information.
- Let descriptive names explain routine operations. Keep comments about policy or intent current, and remove them when the underlying condition no longer applies.
- Give TODO comments the remaining action and the condition that will let the work proceed. Link a task or issue when one exists.

This KDoc spells out both the short-month behavior and the distinction between an occurrence and the original day of the plan.

```kotlin
/**
 * Returns the due date for a monthly plan occurrence in [month].
 *
 * A plan anchored to day 31 falls on the last day of a shorter month.
 * Keep the original [anchorDay] for later occurrences so a February
 * due date does not shift the plan to an earlier day in March.
 *
 * @throws IllegalArgumentException if [anchorDay] is outside 1 through 31.
 */
fun monthlyDueDate(month: YearMonth, anchorDay: Int): LocalDate {
    require(anchorDay in 1..31)
    return month.atDay(minOf(anchorDay, month.lengthOfMonth()))
}
```

A storage comment can explain why two records must be written together. Keep it immediately above the operation that enforces the rule.

```kotlin
// Insert the payment and update the outstanding balance in one transaction.
// If either write fails, roll back both so a retry starts from the same balance.
```

## Review and verification

- Walk the normal entry point and the applicable empty, failure, retry, or existing-data paths.
- Test rules at the boundary where they live. A focused unit test can verify February and March due dates. A UI check can verify that the screen displays the resulting date in the selected language.
- Verify that a new file or helper has a clear owner, each new dependency has a specific purpose, and each explanatory comment describes a real invariant or trade-off.
- Follow the commit and verification instructions in [AGENTS.md](AGENTS.md).
