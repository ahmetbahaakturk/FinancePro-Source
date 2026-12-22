package main

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"strings"
)

var errProviderKey = errors.New("provider rejected credential or model access")
var errProviderLimit = errors.New("provider credit or rate limit")
var errProviderFormat = errors.New("provider did not return the requested result")

func sendModelJSON(ctx context.Context, client *http.Client, url string, headers map[string]string, payload any, reply any) error {
	data, err := json.Marshal(payload)
	if err != nil {
		return errProvider
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, url, bytes.NewReader(data))
	if err != nil {
		return errProvider
	}
	req.Header.Set("Content-Type", "application/json")
	for k, v := range headers {
		req.Header.Set(k, v)
	}
	res, err := client.Do(req)
	if err != nil {
		return errProvider
	}
	defer res.Body.Close()
	switch res.StatusCode {
	case 200:
	case 401, 403, 404:
		return errProviderKey
	case 402, 429:
		return errProviderLimit
	case 400, 422:
		return errProviderFormat
	default:
		return errProvider
	}
	const limit = 1 << 18
	b, err := io.ReadAll(io.LimitReader(res.Body, limit+1))
	if err != nil || len(b) > limit || json.Unmarshal(b, reply) != nil {
		return errProviderFormat
	}
	return nil
}
func requestSelected(ctx context.Context, client *http.Client, c modelConnection, instructions, name string, schema json.RawMessage, input []byte, tokens int, out any) error {
	if c.key == "" {
		return errProviderKey
	}
	if c.Provider == "openai" {
		effort := liveProfile.effort
		if c.Model == "gpt-6-luna" {
			effort = "low"
		}
		return requestStructured(ctx, client, c.key, liveModelProfile{c.Model, effort}, instructions, name, schema, input, tokens, out)
	}
	user := map[string]string{"role": "user", "content": string(input)}
	var content string
	switch c.Provider {
	case "anthropic":
		payload := map[string]any{"model": c.Model, "max_tokens": tokens, "system": instructions, "messages": []any{user},
			"output_config": map[string]any{"format": map[string]any{"type": "json_schema", "schema": schema}}}
		var reply struct {
			Stop    string `json:"stop_reason"`
			Content []struct{ Type, Text string }
		}
		err := sendModelJSON(ctx, client, "https://api.anthropic.com/v1/messages", map[string]string{"x-api-key": c.key, "anthropic-version": "2023-06-01"}, payload, &reply)
		if err != nil {
			return err
		}
		if reply.Stop != "end_turn" {
			return errProviderFormat
		}
		for _, part := range reply.Content {
			if part.Type == "text" {
				if content != "" {
					return errProviderFormat
				}
				content = part.Text
			}
		}
	case "openrouter":
		payload := map[string]any{"model": c.Model, "max_tokens": tokens, "messages": []any{map[string]string{"role": "system", "content": instructions}, user},
			"provider":        map[string]any{"require_parameters": true, "data_collection": "deny"},
			"response_format": map[string]any{"type": "json_schema", "json_schema": map[string]any{"name": name, "strict": true, "schema": schema}}}
		var reply struct {
			Choices []struct {
				Finish  string `json:"finish_reason"`
				Message struct{ Content string }
			}
		}
		err := sendModelJSON(ctx, client, "https://openrouter.ai/api/v1/chat/completions", map[string]string{"Authorization": "Bearer " + c.key}, payload, &reply)
		if err != nil {
			return err
		}
		if len(reply.Choices) != 1 || reply.Choices[0].Finish != "stop" {
			return errProviderFormat
		}
		content = reply.Choices[0].Message.Content
	default:
		return errBadRequest
	}
	if content == "" || strictJSON(strings.NewReader(content), out) != nil {
		return errProviderFormat
	}
	return nil
}
