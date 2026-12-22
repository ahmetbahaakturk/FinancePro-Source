package main

import (
	"bytes"
	"context"
	"encoding/json"
	"io"
	"net/http"
	"os"
	"slices"
	"testing"
	"time"
)

type providerUsage struct {
	Input        int `json:"input_tokens"`
	Output       int `json:"output_tokens"`
	InputDetails struct {
		Cached int `json:"cached_tokens"`
	} `json:"input_tokens_details"`
	OutputDetails struct {
		Reasoning int `json:"reasoning_tokens"`
	} `json:"output_tokens_details"`
}

// Record billable counts only for these fixed fictional requests. Never log headers or provider response text.
func comparisonClient(usage *providerUsage) *http.Client {
	return &http.Client{
		Timeout:       44 * time.Second,
		CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse },
		Transport: liveTransport(func(r *http.Request) (*http.Response, error) {
			res, err := http.DefaultTransport.RoundTrip(r)
			if err != nil {
				return nil, err
			}
			defer res.Body.Close()
			raw, err := io.ReadAll(io.LimitReader(res.Body, (1<<18)+1))
			if err != nil {
				return nil, err
			}
			var result struct {
				Usage providerUsage `json:"usage"`
			}
			if json.Unmarshal(raw, &result) == nil {
				*usage = result.Usage
			}
			res.Body = io.NopCloser(bytes.NewReader(raw))
			return res, nil
		}),
	}
}

type modelComparisonCase struct {
	name string
	data syntheticBatch
}

func modelComparisonCases(t *testing.T) []modelComparisonCase {
	single, expected := sampleLive(t)
	return []modelComparisonCase{
		{"ordinary", syntheticBatch{withFullHistory(t, single), []liveGroup{expected}}},
		{"mixed", mixedPayments(t)},
		{"maximum", maximumPayments(t)},
	}
}

func TestComparisonFixtures(t *testing.T) {
	for _, fixture := range modelComparisonCases(t) {
		in := fixture.data.input
		if !in.valid() {
			t.Fatalf("invalid %s fixture", fixture.name)
		}
		if fixture.name == "maximum" && (len(in.Events) != maxLiveEvents || len(in.Prior) != maxLivePrior) {
			t.Fatal("maximum fixture does not reach both limits")
		}
		want := fixture.data.expected
		checked, err := in.checked(liveDecision{slices.Clone(want)})
		if err != nil || gradePaymentGroups(want, checked.Groups) != len(want) {
			t.Fatalf("invalid %s answers", fixture.name)
		}
	}
}

// Explicit opt-in: three calls for each of the two profiles using the same request inputs, prompt and ledger rules.
func TestCompareLiveModels(t *testing.T) {
	if os.Getenv("FINANCEPRO_COMPARE_SYNTHETIC_MODELS") != "1" {
		t.Skip("opt in to the six-call model comparison")
	}
	key := os.Getenv("OPENAI_API_KEY")
	if key == "" {
		t.Fatal("missing operator credential")
	}
	profiles := []liveModelProfile{{model: "gpt-6-luna", effort: "low"}, {model: "gpt-6.2-sol", effort: "medium"}}
	for _, fixture := range modelComparisonCases(t) {
		for _, profile := range profiles {
			t.Run(fixture.name+"/"+profile.model, func(t *testing.T) {
				var usage providerUsage
				ctx, cancel := context.WithTimeout(context.Background(), 44*time.Second)
				defer cancel()
				start := time.Now()
				sample := fixture.data
				proposed, err := interpretLive(ctx, comparisonClient(&usage), key, sample.input, profile)
				elapsed := time.Since(start).Round(time.Millisecond)
				if err != nil {
					t.Fatalf("classification failed after %s (input=%d output=%d)", elapsed, usage.Input, usage.Output)
				}
				rawScore := gradePaymentGroups(sample.expected, proposed.Groups)
				checked, err := sample.input.checked(proposed)
				if err != nil {
					t.Fatal("provider returned an invalid decision structure")
				}
				score := gradePaymentGroups(sample.expected, checked.Groups)
				t.Logf("events=%d prior=%d decisions=%d raw_correct=%d ledger_correct=%d input=%d output=%d cached=%d reasoning=%d latency=%s",
					len(sample.input.Events), len(sample.input.Prior), len(sample.expected), rawScore, score, usage.Input, usage.Output,
					usage.InputDetails.Cached, usage.OutputDetails.Reasoning, elapsed)
				if usage.Input == 0 || usage.Output == 0 {
					t.Error("provider usage unavailable")
				}
				if score != len(sample.expected) {
					t.Errorf("expected %d exact ledger decisions", len(sample.expected))
				}
			})
		}
	}
}
