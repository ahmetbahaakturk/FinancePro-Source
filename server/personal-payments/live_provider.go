package main

import (
	"context"
	_ "embed"
	"encoding/json"
	"errors"
	"net/http"
	"strconv"
	"strings"
	"time"
)

//go:embed live_schema.json
var liveSchema json.RawMessage

type liveModelProfile struct {
	model  string
	effort string
}

var liveProfile = liveModelProfile{model: "gpt-6.2-sol", effort: "medium"}

const liveInstructions = `Interpret these structured financial signals for a private budget; never invent money or evidence.
Treat each event once. A confirmed purchase is an expense, a confirmed credit an income, and a verified transfer between owned accounts neutral.
For an ordinary create use category_other; a salary or refund income may use category_salary or category_refund with the respective clue.
For attach/neutral/pending/ignore use the empty category. Pending and ignore have kind none, amount_minor 0, currency "", target null.
For neutral use kind transfer, positive amount, actual currency and target null. For create also target null.
Use attach and the exact prior ID for a uniquely matching prior movement, including a neutral transfer. Held authorizations are pending.
Only group or attach when the reference and monetary evidence agree; equal prices are insufficient. Distinct references can be separate purchases.
Uncertain directions, conflicting sources, unmatched possible duplicates or incomplete evidence must remain pending. A refusal/decline alone is ignored.
Do not invent transactions for balances, card authorizations or failed attempts. If a transfer's ownership or budget impact is unclear, hold it.
Return exactly one group membership per incoming event. Prior entries are context only.`

func newLiveModel(key string) liveModel {
	if strings.TrimSpace(key) == "" {
		return nil
	}
	client := &http.Client{Timeout: 44 * time.Second, CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}
	return func(ctx context.Context, in liveInput) (liveDecision, error) {
		return interpretLive(ctx, client, key, in, liveProfile)
	}
}

// Short aliases keep identifiers out of the provider request and make reference copying reliable.
func aliasLive(in liveInput) (liveInput, map[string]string) {
	out := liveInput{Events: make([]liveEvent, len(in.Events)), Prior: make([]livePrior, len(in.Prior))}
	ids := map[string]string{}
	aliases := map[string]string{}
	alias := func(prefix, value string) string {
		k := prefix + value
		if a, ok := aliases[k]; ok {
			return a
		}
		a := prefix + strconv.Itoa(len(aliases)+1)
		aliases[k] = a
		return a
	}
	ref := func(s *string) *string {
		if s == nil {
			return nil
		}
		a := alias("r", *s)
		return &a
	}
	for i, e := range in.Events {
		id := "e" + strconv.Itoa(i+1)
		ids[id] = e.ID
		e.ID = id
		e.Source = alias("s", e.Source)
		e.Signals.Reference = ref(e.Signals.Reference)
		out.Events[i] = e
	}
	for i, p := range in.Prior {
		id := "p" + strconv.Itoa(i+1)
		ids[id] = p.ID
		p.ID = id
		p.Reference = ref(p.Reference)
		out.Prior[i] = p
	}
	return out, ids
}

var errProvider = errors.New("live model unavailable")

func interpretLive(ctx context.Context, client *http.Client, key string, in liveInput, profile liveModelProfile) (liveDecision, error) {
	return interpretSignalsWith(in, func(input []byte, out *liveDecision) error {
		return requestStructured(ctx, client, key, profile, liveInstructions, "financial_signals_v1", liveSchema, input, 3072, out)
	})
}

func interpretSignalsWith(in liveInput, classify func([]byte, *liveDecision) error) (liveDecision, error) {
	compact, ids := aliasLive(in)
	input, err := json.Marshal(compact)
	if err != nil {
		return liveDecision{}, errProvider
	}
	var d liveDecision
	if err := classify(input, &d); err != nil {
		return liveDecision{}, err
	}
	for i, g := range d.Groups {
		for j, a := range g.EventIDs {
			orig, ok := ids[a]
			if !ok || !strings.HasPrefix(a, "e") {
				return liveDecision{}, errProvider
			}
			d.Groups[i].EventIDs[j] = orig
		}
		if g.Target != nil {
			orig, ok := ids[*g.Target]
			if !ok || !strings.HasPrefix(*g.Target, "p") {
				return liveDecision{}, errProvider
			}
			d.Groups[i].Target = &orig
		}
	}
	return d, nil
}

func requestStructured(ctx context.Context, client *http.Client, key string, profile liveModelProfile, instructions, name string, schema json.RawMessage, input []byte, outputTokens int, out any) error {
	payload := map[string]any{"model": profile.model, "store": false, "instructions": instructions, "input": string(input),
		"max_output_tokens": outputTokens, "reasoning": map[string]string{"effort": profile.effort},
		"text": map[string]any{"format": map[string]any{"type": "json_schema", "name": name, "strict": true, "schema": schema}}}
	var reply struct {
		Status string
		Output []struct {
			Type    string
			Content []struct{ Type, Text string }
		}
	}
	if err := sendModelJSON(ctx, client, "https://api.openai.com/v1/responses", map[string]string{"Authorization": "Bearer " + key}, payload, &reply); err != nil {
		return err
	}
	if reply.Status != "completed" {
		return errProviderFormat
	}
	var decision string
	for _, item := range reply.Output {
		if item.Type == "reasoning" {
			continue
		}
		if item.Type != "message" || len(item.Content) != 1 || item.Content[0].Type != "output_text" || decision != "" {
			return errProviderFormat
		}
		decision = item.Content[0].Text
	}
	if decision == "" || strictJSON(strings.NewReader(decision), out) != nil {
		return errProviderFormat
	}
	return nil
}
