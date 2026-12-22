package main

import (
	_ "embed"
	"encoding/json"
	"flag"
	"fmt"
	"net/http"
	"os"
	"slices"
	"strings"
	"time"

	"financepro/personalpayments/internal/modelreport"
)

//go:embed cases.json
var fixtures []byte

type testCase struct {
	Name     string          `json:"name"`
	Input    json.RawMessage `json:"input"`
	Expected []group         `json:"expected"`
}

type group struct {
	EventIDs    []string `json:"event_ids"`
	Action      string   `json:"action"`
	Kind        string   `json:"kind"`
	AmountMinor int64    `json:"amount_minor"`
	Currency    string   `json:"currency"`
	Target      *string  `json:"target"`
}

// The order of returned groups and their evidence does not change the financial decision.
func matches(expected, actual []group) bool {
	if len(expected) != len(actual) {
		return false
	}
	for _, want := range expected {
		found := slices.ContainsFunc(actual, func(got group) bool {
			gotTarget := got.Target
			wantTarget := want.Target
			return got.Action == want.Action && got.Kind == want.Kind &&
				got.AmountMinor == want.AmountMinor && got.Currency == want.Currency &&
				((gotTarget == nil && wantTarget == nil) ||
					(gotTarget != nil && wantTarget != nil && *gotTarget == *wantTarget)) &&
				slices.Equal(sortedIDs(got.EventIDs), sortedIDs(want.EventIDs))
		})
		if !found {
			return false
		}
	}
	return true
}

func sortedIDs(ids []string) []string {
	result := slices.Clone(ids)
	slices.Sort(result)
	return result
}

func run(model, key, reportPath string) int {
	if model != "gpt-6-luna" && model != "gpt-6.2-sol" {
		fmt.Fprintln(os.Stderr, "Select gpt-6-luna or gpt-6.2-sol.")
		return 2
	}
	if strings.TrimSpace(key) == "" {
		fmt.Fprintln(os.Stderr, "OPENAI_API_KEY is missing.")
		return 2
	}
	var cases []testCase
	if err := json.Unmarshal(fixtures, &cases); err != nil || len(cases) == 0 {
		fmt.Fprintln(os.Stderr, "Cannot read bundled cases.")
		return 2
	}
	client := &http.Client{Timeout: 90 * time.Second, CheckRedirect: func(*http.Request, []*http.Request) error {
		return http.ErrUseLastResponse
	}}
	return runCases(client, model, key, reportPath, cases)
}

func runCases(client *http.Client, model, key, reportPath string, cases []testCase) int {
	passed := 0
	outcomes := make(map[string]bool, len(cases))
	var inputTokens, outputTokens int
	fmt.Printf("Model %s · synthetic reconciliation\n", model)
	for _, tc := range cases {
		response, err := evaluate(client, key, model, tc.Input)
		if err != nil {
			fmt.Fprintf(os.Stderr, "Stopped on %q: %v. Evaluation incomplete.\n", tc.Name, err)
			return 1
		}
		inputTokens += response.InputTokens
		outputTokens += response.OutputTokens
		outcomes[tc.Name] = matches(tc.Expected, response.Groups)
		if outcomes[tc.Name] {
			fmt.Printf("PASS %s\n", tc.Name)
			passed++
		} else {
			fmt.Printf("FAIL %s\n", tc.Name)
		}
	}
	fmt.Printf("%d/%d passed · %d input tokens · %d output tokens\n", passed, len(cases), inputTokens, outputTokens)
	if reportPath != "" {
		fingerprint := modelreport.Fingerprint(fixtures, schema, instructions)
		if err := modelreport.Write(reportPath, model, outcomes, fingerprint); err != nil {
			fmt.Fprintln(os.Stderr, "Could not write the completed evaluation report.")
			return 1
		}
	}
	if passed != len(cases) {
		return 1
	}
	return 0
}

func main() {
	model := flag.String("model", "gpt-6-luna", "model to evaluate on bundled synthetic cases")
	reportPath := flag.String("report", "", "write a readiness report after all cases receive valid responses")
	flag.Parse()
	os.Exit(run(*model, os.Getenv("OPENAI_API_KEY"), *reportPath))
}
