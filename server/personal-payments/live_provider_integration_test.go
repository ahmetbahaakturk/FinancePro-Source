package main

import (
	"context"
	"fmt"
	"os"
	"slices"
	"strings"
	"testing"
	"time"
)

type syntheticBatch struct {
	input    liveInput
	expected []liveGroup
}

// The expected ledger groups stay in the test process; only input is sent to the provider.
func mixedPayments(t *testing.T) syntheticBatch {
	t.Helper()
	in, purchase := sampleLive(t)
	events := []liveEvent{in.Events[0]}
	add := func(channel string, amount int64, ref string, clues ...string) liveEvent {
		e := in.Events[0]
		e.ID = testUUID(t)
		e.Channel = channel
		e.Signals = liveSignals{Clues: clues, Amounts: []liveMoney{{amount, "TRY"}}, Reference: sref(strings.Repeat(ref, 64))}
		events = append(events, e)
		return e
	}
	duplicate := add("bank_push", 15000, "a", "purchase", "debit", "completed")
	purchase.EventIDs = append(purchase.EventIDs, duplicate.ID)
	second := add("sms", 15000, "c", "purchase", "debit", "completed")
	own := add("sms", 34000, "d", "own", "transfer", "debit", "completed")
	payroll := add("sms", 2150000, "e", "salary", "credit", "completed")
	auth := add("bank_push", 48000, "f", "purchase", "pending")
	decline := add("bank_push", 23000, "0", "purchase", "declined")
	late := add("sms", 85000, "1", "purchase", "debit", "completed")
	prior := livePrior{testUUID(t), "expense", late.Signals.Amounts[0], late.Received, late.Signals.Reference}
	in.Events, in.Prior = events, []livePrior{prior}
	expected := []liveGroup{
		purchase, monetaryGroup(second, "create", "expense", "category_other"),
		monetaryGroup(own, "neutral", "transfer", ""), monetaryGroup(payroll, "create", "income", "category_salary"),
		hold([]string{auth.ID}), {EventIDs: []string{decline.ID}, Action: "ignore", Kind: "none"},
		{[]string{late.ID}, "attach", "expense", late.Signals.Amounts[0], &prior.ID, ""},
	}
	return syntheticBatch{in, expected}
}

func monetaryGroup(e liveEvent, action, kind, category string) liveGroup {
	return liveGroup{[]string{e.ID}, action, kind, e.Signals.Amounts[0], nil, category}
}

func withFullHistory(t *testing.T, in liveInput) liveInput {
	t.Helper()
	for i := len(in.Prior); i < maxLivePrior; i++ {
		in.Prior = append(in.Prior, livePrior{testUUID(t), "expense", liveMoney{int64(1000 + i), "EUR"},
			in.Events[0].Received - int64(i)*60_000, sref(fmt.Sprintf("%064x", 2048+i))})
	}
	return in
}

func maximumPayments(t *testing.T) syntheticBatch {
	t.Helper()
	data := mixedPayments(t)
	data.input = withFullHistory(t, data.input)
	add := func(amount int64, currency string, clues ...string) liveEvent {
		e := data.input.Events[0]
		e.ID = testUUID(t)
		e.Signals = liveSignals{clues, []liveMoney{{amount, currency}}, nil}
		data.input.Events = append(data.input.Events, e)
		return e
	}
	refund := add(8490, "USD", "refund", "credit", "completed")
	unknown := add(260000, "TRY", "transfer", "debit", "completed")
	fee := add(30, "EUR", "fee", "debit", "completed")
	disputed := add(3950, "EUR", "purchase", "debit", "completed")
	// An unreferenced movement matches two previous amounts and must not be booked again.
	for _, idx := range []int{7, 23} {
		data.input.Prior[idx].liveMoney = disputed.Signals.Amounts[0]
	}
	data.expected = append(data.expected, monetaryGroup(refund, "create", "income", "category_refund"),
		hold([]string{unknown.ID}), monetaryGroup(fee, "create", "expense", "category_other"), hold([]string{disputed.ID}))
	return data
}

func gradePaymentGroups(want, got []liveGroup) (matches int) {
	for _, expected := range want {
		count := 0
		for _, g := range got {
			if g.Action != expected.Action || g.Kind != expected.Kind || g.liveMoney != expected.liveMoney || g.Category != expected.Category ||
				len(g.EventIDs) != len(expected.EventIDs) || (g.Target == nil) != (expected.Target == nil) ||
				(g.Target != nil && *g.Target != *expected.Target) {
				continue
			}
			if slices.Equal(slices.Sorted(slices.Values(g.EventIDs)), slices.Sorted(slices.Values(expected.EventIDs))) {
				count++
			}
		}
		if count == 1 {
			matches++
		}
	}
	return matches
}

// An operator can verify the configured model with one paid request using fictional signals.
func TestLiveProviderSyntheticBatch(t *testing.T) {
	if os.Getenv("FINANCEPRO_RUN_SYNTHETIC_LIVE") != "1" {
		t.Skip("enable the opt-in synthetic provider test")
	}
	classify := newLiveModel(os.Getenv("OPENAI_API_KEY"))
	if classify == nil {
		t.Fatal("missing operator credential")
	}
	sample := mixedPayments(t)
	ctx, cancel := context.WithTimeout(context.Background(), 44*time.Second)
	defer cancel()
	decision, err := classify(ctx, sample.input)
	if err != nil {
		t.Fatal("provider did not complete the synthetic classification")
	}
	decision, err = sample.input.checked(decision)
	if err != nil || gradePaymentGroups(sample.expected, decision.Groups) != len(sample.expected) {
		t.Fatal("unexpected ledger decisions")
	}
}
