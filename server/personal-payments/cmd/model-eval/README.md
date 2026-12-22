# Personal payment model evaluation

This command compares model decisions with expected results for eight fictional Turkish bank message batches. The cases cover paired SMS and push notifications, independent purchases with identical amounts, transfers between owned accounts, payroll and verification messages. Three delayed cases include previously recorded movements. They check attachment to a purchase, attachment to an existing transfer, and holding a message when two existing purchases are equally plausible. The command sends only each case's input, never its name or expected result. It cannot read messages from a phone or write to a budget.

From `server/personal-payments`, run the offline checks with `go test ./cmd/model-eval`. To run a model evaluation, make `OPENAI_API_KEY` available in the server shell environment and run:

```sh
go run ./cmd/model-eval
```

The default model is `gpt-6-luna`. Each run sends one standard Responses API request per fixture with storage disabled. If Luna makes a material accounting error, run `go run ./cmd/model-eval -model gpt-6.2-sol` for a deliberate comparison on the identical inputs. Each live run consumes API credits. There is no retry or automatic model switch.

Add `-report results.json` to save the model, suite fingerprint and individual pass/fail outcomes after every case receives a valid provider response. A failed classification is recorded. An interrupted run leaves the destination untouched.

A case passes only if all evidence groups, actions, movement types, amounts, currencies and existing-record links match. Group ordering is immaterial. The terminal shows pass/fail and token usage returned by the provider. The JSON file contains the model, completion time, suite fingerprint and case outcomes. A failed case or incomplete request makes the process exit unsuccessfully. This evaluates a narrow reconciliation schema. The Android queue and ledger have separate integration tests.
