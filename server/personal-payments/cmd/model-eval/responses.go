package main

import (
	"bytes"
	_ "embed"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"strings"
)

//go:embed schema.json
var schema json.RawMessage

//go:embed instructions.txt
var instructions string

type result struct {
	Groups                    []group
	InputTokens, OutputTokens int
}

// Required zero-valued fields still carry meaning. Missing money or a missing target must not score as an explicit zero or null.
func (g *group) UnmarshalJSON(data []byte) error {
	var fields struct {
		EventIDs []string        `json:"event_ids"`
		Action   *string         `json:"action"`
		Kind     *string         `json:"kind"`
		Amount   *int64          `json:"amount_minor"`
		Currency *string         `json:"currency"`
		Target   json.RawMessage `json:"target"`
	}
	decoder := json.NewDecoder(bytes.NewReader(data))
	decoder.DisallowUnknownFields()
	if err := decoder.Decode(&fields); err != nil || len(fields.EventIDs) == 0 ||
		fields.Action == nil || fields.Kind == nil || fields.Amount == nil || fields.Currency == nil || fields.Target == nil {
		return errors.New("incomplete decision group")
	}
	var target *string
	if err := json.Unmarshal(fields.Target, &target); err != nil {
		return errors.New("invalid decision target")
	}
	*g = group{fields.EventIDs, *fields.Action, *fields.Kind, *fields.Amount, *fields.Currency, target}
	return nil
}

func evaluate(client *http.Client, key, model string, input json.RawMessage) (result, error) {
	payload := map[string]any{
		"model": model, "store": false, "instructions": instructions,
		"input": string(input), "max_output_tokens": 2048,
		"reasoning": map[string]string{"effort": "low"},
		"text": map[string]any{"format": map[string]any{
			"type": "json_schema", "name": "reconciliation_eval", "strict": true, "schema": schema,
		}},
	}
	body, err := json.Marshal(payload)
	if err != nil {
		return result{}, errors.New("cannot encode evaluation request")
	}
	req, err := http.NewRequest(http.MethodPost, "https://api.openai.com/v1/responses", bytes.NewReader(body))
	if err != nil {
		return result{}, errors.New("cannot initialize request")
	}
	req.Header.Set("Authorization", "Bearer "+key)
	req.Header.Set("Content-Type", "application/json")
	res, err := client.Do(req)
	if err != nil {
		return result{}, errors.New("OpenAI request failed")
	}
	defer res.Body.Close()
	if res.StatusCode != http.StatusOK {
		return result{}, fmt.Errorf("OpenAI returned HTTP %d", res.StatusCode)
	}
	return decodeResponse(res.Body)
}

func decodeResponse(reader io.Reader) (result, error) {
	var response struct {
		Status string
		Output []struct {
			Type    string
			Content []struct{ Type, Text string }
		}
		Usage struct {
			InputTokens  int `json:"input_tokens"`
			OutputTokens int `json:"output_tokens"`
		}
	}
	if err := json.NewDecoder(io.LimitReader(reader, 1<<20)).Decode(&response); err != nil || response.Status != "completed" {
		return result{}, errors.New("missing or incomplete OpenAI response")
	}
	var outputs []string
	for _, item := range response.Output {
		if item.Type == "reasoning" {
			continue
		}
		if item.Type != "message" {
			return result{}, errors.New("unexpected output item")
		}
		for _, part := range item.Content {
			if part.Type != "output_text" {
				return result{}, errors.New("model did not return a decision")
			}
			outputs = append(outputs, part.Text)
		}
	}
	var decision struct {
		Groups []group `json:"groups"`
	}
	if len(outputs) != 1 {
		return result{}, errors.New("expected exactly one decision")
	}
	decoder := json.NewDecoder(strings.NewReader(outputs[0]))
	decoder.DisallowUnknownFields()
	if err := decoder.Decode(&decision); err != nil || decision.Groups == nil || decoder.Decode(new(any)) != io.EOF {
		return result{}, errors.New("invalid decision format")
	}
	return result{decision.Groups, response.Usage.InputTokens, response.Usage.OutputTokens}, nil
}
