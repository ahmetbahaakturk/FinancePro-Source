package main

import (
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

type transportFunc func(*http.Request) (*http.Response, error)

func (f transportFunc) RoundTrip(req *http.Request) (*http.Response, error) { return f(req) }

func TestBundledCasesCoverEveryEventExactlyOnce(t *testing.T) {
	var cases []testCase
	if err := json.Unmarshal(fixtures, &cases); err != nil || len(cases) == 0 {
		t.Fatal("invalid fixture file")
	}
	for _, tc := range cases {
		t.Run(tc.Name, func(t *testing.T) {
			var batch struct{ Events []struct{ ID string } }
			if err := json.Unmarshal(tc.Input, &batch); err != nil || len(batch.Events) == 0 {
				t.Fatal("missing events")
			}
			ids := make(map[string]bool)
			for _, event := range batch.Events {
				if _, exists := ids[event.ID]; event.ID == "" || exists {
					t.Fatal("missing or duplicate event ID")
				}
				ids[event.ID] = false
			}
			for _, group := range tc.Expected {
				if len(group.EventIDs) == 0 {
					t.Fatal("empty group")
				}
				for _, id := range group.EventIDs {
					if seen, exists := ids[id]; !exists || seen {
						t.Fatal("unknown or repeated evidence")
					}
					ids[id] = true
				}
			}
			for _, seen := range ids {
				if !seen {
					t.Fatal("event omitted")
				}
			}
		})
	}
}

func TestScoring(t *testing.T) {
	first := group{[]string{"a", "b"}, "create", "expense", 500, "TRY", nil}
	second := group{[]string{"c"}, "create", "expense", 500, "TRY", nil}
	want := []group{first, second}
	reversed := first
	reversed.EventIDs = []string{"b", "a"}
	if !matches(want, []group{second, reversed}) {
		t.Fatal("ordering must not affect the score")
	}
	incorrect := first
	incorrect.Kind = "income"
	duplicateEvidence := first
	duplicateEvidence.EventIDs = []string{"a", "a"}
	for _, wrong := range [][]group{{first}, {first, first}, {incorrect, second}, {duplicateEvidence, second}} {
		if matches(want, wrong) {
			t.Fatal("incorrect financial decision accepted")
		}
	}
}

func TestGroupRejectsMissingAndNullFinancialFields(t *testing.T) {
	const ignored = `{"event_ids":["e"],"action":"ignore","kind":"none","amount_minor":0,"currency":"","target":null}`
	for _, invalid := range []string{
		strings.Replace(ignored, `,"target":null`, "", 1),
		strings.Replace(ignored, `,"amount_minor":0`, "", 1),
		strings.Replace(ignored, `"amount_minor":0`, `"amount_minor":null`, 1),
		strings.Replace(ignored, `,"currency":""`, "", 1),
		strings.Replace(ignored, `"currency":""`, `"currency":null`, 1),
	} {
		var decoded group
		if err := json.Unmarshal([]byte(invalid), &decoded); err == nil {
			t.Fatal("incomplete decision accepted")
		}
	}
}

func TestEvaluateSendsOnlyInputAndAcceptsStructuredAnswer(t *testing.T) {
	input := json.RawMessage(`{"events":[{"id":"e"}]}`)
	client := &http.Client{Transport: transportFunc(func(req *http.Request) (*http.Response, error) {
		if req.URL.String() != "https://api.openai.com/v1/responses" || req.Method != http.MethodPost {
			t.Fatal("wrong API target")
		}
		var request struct {
			Input string
			Store *bool
			Text  struct {
				Format struct {
					Strict bool
					Schema json.RawMessage
				}
			}
		}
		if err := json.NewDecoder(req.Body).Decode(&request); err != nil ||
			request.Input != string(input) || request.Store == nil || *request.Store ||
			!request.Text.Format.Strict || !json.Valid(request.Text.Format.Schema) {
			t.Fatal("request violated data or format boundary")
		}
		return &http.Response{StatusCode: 200, Body: io.NopCloser(strings.NewReader(
			`{"status":"completed","output":[{"type":"reasoning"},{"type":"message","content":[{"type":"output_text","text":"{\"groups\":[]}"}]}],"usage":{"input_tokens":12,"output_tokens":5}}`))}, nil
	})}
	result, err := evaluate(client, "fixture-token", "gpt-6-luna", input)
	if err != nil || result.InputTokens != 12 || result.OutputTokens != 5 {
		t.Fatal("usage or response was lost")
	}
}

func TestRejectsPartialOrRefusedOutput(t *testing.T) {
	for _, raw := range []string{
		`{"status":"incomplete","output":[]}`,
		`{"status":"completed","output":[{"type":"message","content":[{"type":"refusal"}]}]}`,
		`{"status":"completed","output":[{"type":"message","content":[{"type":"output_text","text":"{}"}]}]}`,
	} {
		if _, err := decodeResponse(strings.NewReader(raw)); err == nil {
			t.Fatal("invalid output was accepted")
		}
	}
}

func TestDoesNotEchoTransportErrors(t *testing.T) {
	client := &http.Client{Transport: transportFunc(func(*http.Request) (*http.Response, error) {
		return nil, errors.New("example sensitive text")
	})}
	_, err := evaluate(client, "fixture-token", "gpt-6-luna", json.RawMessage(`{}`))
	if err == nil || strings.Contains(err.Error(), "sensitive") {
		t.Fatal("unsafe transport error")
	}
}

func TestReportRequiresACompleteRun(t *testing.T) {
	var cases []testCase
	if err := json.Unmarshal(fixtures, &cases); err != nil {
		t.Fatal(err)
	}
	path := filepath.Join(t.TempDir(), "results.json")
	calls := 0
	interrupt := false
	client := &http.Client{Transport: transportFunc(func(req *http.Request) (*http.Response, error) {
		calls++
		if interrupt && calls == 2 {
			return nil, errors.New("offline")
		}
		const emptyGroups = `{"status":"completed","output":[{"type":"message","content":[{"type":"output_text","text":"{\"groups\":[]}"}]}]}`
		return &http.Response{StatusCode: 200, Body: io.NopCloser(strings.NewReader(emptyGroups))}, nil
	})}
	if status := runCases(client, "gpt-6-luna", "synthetic", path, cases); status != 1 {
		t.Fatal("empty decisions incorrectly passed")
	}
	saved, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	var report struct{ Outcomes map[string]bool }
	if err := json.Unmarshal(saved, &report); err != nil || len(report.Outcomes) != len(cases) {
		t.Fatal("missing completed outcomes")
	}
	for _, tc := range cases {
		if passed, ok := report.Outcomes[tc.Name]; !ok || passed {
			t.Fatal("incorrect completed outcome")
		}
	}
	calls, interrupt = 0, true
	if status := runCases(client, "gpt-6-luna", "synthetic", path, cases); status != 1 {
		t.Fatal("interrupted evaluation succeeded")
	}
	after, err := os.ReadFile(path)
	if err != nil || string(saved) != string(after) {
		t.Fatal("interrupted run modified completed report")
	}
}
