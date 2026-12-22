package main

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"strconv"
	"strings"
	"testing"
)

const syntheticGroup = `{"groups":[{"events":[1],"kind":"expense","amount_minor":1234,"currency":"USD","amount_quote":"12.34","merchant":"Demo Market","reference":"","category":"category_groceries","matched_alias":"","prior":0}]}`

func TestManagedKeyRequiresMatchingOwner(t *testing.T) {
	ambient := managedOpenAI{key: "synthetic"}
	bound := managedOpenAI{ownerID: testOwner, key: "synthetic"}
	if ambient.keyFor(testOwner) != "" || bound.keyFor(testRecord) != "" || bound.keyFor(testOwner) != "synthetic" {
		t.Fatal("managed credential must be explicitly bound to this owner")
	}
}

func TestMissingProviderKeyMakesNoRequest(t *testing.T) {
	client := &http.Client{Transport: liveTransport(func(*http.Request) (*http.Response, error) {
		t.Fatal("missing key must not send model input")
		return nil, errProvider
	})}
	for _, provider := range providerCatalog {
		err := requestSelected(context.Background(), client, modelConnection{Provider: provider.ID}, "", "", nil, nil, 1, nil)
		if !errors.Is(err, errProviderKey) {
			t.Fatal("missing key accepted")
		}
	}
}

// This opt-in check sends one fictional payment to the operator's configured OpenAI account.
func TestProviderConnectionLive(t *testing.T) {
	if os.Getenv("FINANCEPRO_TEST_PROVIDER_CONNECTION") != "1" {
		t.Skip("opt-in synthetic request")
	}
	key := os.Getenv("OPENAI_API_KEY")
	if key == "" {
		t.Fatal("missing operator credential")
	}
	service := newProviderSettings(nil, nil, managedOpenAI{})
	if err := probeConnection(context.Background(), service.client, modelConnection{Provider: "openai", Model: liveProfile.model, key: key}); err != nil {
		t.Fatal(err)
	}
}

func mockModel(t *testing.T, provider, model, key string, status int, result string) *http.Client {
	t.Helper()
	return &http.Client{Transport: liveTransport(func(r *http.Request) (*http.Response, error) {
		var payload map[string]json.RawMessage
		if json.NewDecoder(r.Body).Decode(&payload) != nil || string(payload["model"]) != strconv.Quote(model) {
			t.Fatal("wrong model")
		}
		var response any
		switch provider {
		case "anthropic":
			if r.URL.String() != "https://api.anthropic.com/v1/messages" || r.Header.Get("x-api-key") != key || r.Header.Get("Authorization") != "" || payload["output_config"] == nil {
				t.Fatal("Claude dialect")
			}
			response = map[string]any{"stop_reason": "end_turn", "content": []any{map[string]string{"type": "text", "text": result}}}
		case "openrouter":
			if r.URL.String() != "https://openrouter.ai/api/v1/chat/completions" || r.Header.Get("Authorization") != "Bearer "+key || payload["response_format"] == nil {
				t.Fatal("OpenRouter dialect")
			}
			response = map[string]any{"choices": []any{map[string]any{"finish_reason": "stop", "message": map[string]string{"content": result}}}}
		case "openai":
			if r.URL.String() != "https://api.openai.com/v1/responses" || r.Header.Get("Authorization") != "Bearer "+key || string(payload["store"]) != "false" {
				t.Fatal("OpenAI dialect")
			}
			response = map[string]any{"status": "completed", "output": []any{map[string]any{"type": "message", "content": []any{map[string]string{"type": "output_text", "text": result}}}}}
		}
		wire, _ := json.Marshal(response)
		return &http.Response{StatusCode: status, Body: io.NopCloser(bytes.NewReader(wire))}, nil
	})}
}

func TestProviderProtocolsAndFailureMessages(t *testing.T) {
	for _, provider := range providerCatalog {
		for _, model := range provider.Models {
			c := modelConnection{Provider: provider.ID, Model: model.ID, key: "fictional-key"}
			for _, tc := range []struct {
				status int
				answer string
				want   error
			}{{200, syntheticGroup, nil}, {200, "incomplete", errProviderFormat}, {401, "", errProviderKey}, {429, "", errProviderLimit}, {503, "", errProvider}} {
				d, err := interpretNoticesAt(context.Background(), mockModel(t, c.Provider, c.Model, c.key, tc.status, tc.answer), c, noticeFixture(t))
				if !errors.Is(err, tc.want) || err == nil && len(d.Groups) != 1 {
					t.Fatalf("%s status %d", model.ID, tc.status)
				}
			}
		}
	}
}

func TestPostgresTestBeforeActivatingProvider(t *testing.T) {
	ctx, admin, db, _ := openTestStore(t)
	digest := sha256.Sum256([]byte("installation"))
	inst := installation{testUUID(t), testUUID(t), digest[:]}
	if err := db.Register(ctx, inst); err != nil {
		t.Fatal(err)
	}
	defer admin.Exec(context.Background(), "DELETE FROM financepro.rehearsal_installations WHERE id=$1", inst.ID)
	defer admin.Exec(context.Background(), "DELETE FROM financepro.provider_connections WHERE owner_id=$1", inst.OwnerID)
	cipher, err := newQueueCipher(base64.StdEncoding.EncodeToString(bytes.Repeat([]byte{3}, 32)))
	if err != nil {
		t.Fatal(err)
	}
	settings := newProviderSettings(db, cipher, managedOpenAI{inst.OwnerID, "fixture-default"})
	a := api{providers: settings}
	check := func(provider, model, key string, revision int) (string, error) {
		b, _ := json.Marshal(map[string]any{"provider": provider, "model": model, "key": key, "revision": revision})
		r := httptest.NewRequest("PUT", "/model-connection", bytes.NewReader(b))
		r.Header.Set("Content-Type", "application/json")
		w := httptest.NewRecorder()
		err := a.connectProvider(w, r, inst)
		return w.Body.String(), err
	}
	const secret = "fixture-candidate"
	provider, model := "anthropic", "claude-sonnet-5-5"
	settings.client = mockModel(t, provider, model, secret, 401, "")
	if _, err := check(provider, model, secret, 0); !errors.Is(err, errProviderKey) {
		t.Fatal("bad key accepted")
	}
	active, err := settings.active(ctx, inst.OwnerID)
	if err != nil || active.Provider != "openai" || active.Revision != 0 {
		t.Fatal("default replaced")
	}
	settings.client = mockModel(t, provider, model, secret, 200, `{"groups":[]}`)
	if _, err := check(provider, model, secret, 0); !errors.Is(err, errProviderFormat) {
		t.Fatal("bad decision accepted")
	}
	settings.client = mockModel(t, provider, model, secret, 200, syntheticGroup)
	response, err := check(provider, model, secret, 0)
	if err != nil || strings.Contains(response, secret) {
		t.Fatal("activate", err)
	}
	var ciphertext []byte
	if err := admin.QueryRow(ctx, "SELECT key_ciphertext FROM financepro.provider_connections WHERE owner_id=$1", inst.OwnerID).Scan(&ciphertext); err != nil || len(ciphertext) == 0 || bytes.Contains(ciphertext, []byte(secret)) {
		t.Fatal("key storage")
	}
	if _, err := check(provider, model, "", 0); !errors.Is(err, ErrConflict) {
		t.Fatal("stale change accepted")
	}
	if _, err := check("openrouter", "openai/gpt-6-luna", "", 1); !errors.Is(err, errBadRequest) {
		t.Fatal("key reused across providers")
	}
	fresh := newProviderSettings(db, cipher, managedOpenAI{inst.OwnerID, "fixture-default"})
	active, err = fresh.active(ctx, inst.OwnerID)
	if err != nil || active.key != secret || active.Model != model || active.Revision != 1 {
		t.Fatal("lost selected connection")
	}
	w := httptest.NewRecorder()
	if err := a.providerOptions(w, httptest.NewRequest("GET", "/model-connection", nil), inst); err != nil || strings.Contains(w.Body.String(), secret) {
		t.Fatal("catalog leaked secret")
	}
	m := &messageService{store: db, queue: cipher, providers: settings}
	a.messages = m
	in := noticeFixture(t)
	in.Events = in.Events[:1]
	in.Events[0].Message = "Demo Market charged 12.34 USD."
	b, _ := json.Marshal(in)
	req := httptest.NewRequest("PUT", "/", bytes.NewReader(b))
	req.Header.Set("Content-Type", "application/json")
	req.SetPathValue("batch", testUUID(t))
	if err := a.enqueueMessage(httptest.NewRecorder(), req, inst); err != nil {
		t.Fatal(err)
	}
	item, err := db.nextMessage(ctx)
	if err != nil {
		t.Fatal(err)
	}
	if _, err := m.classifyQueued(ctx, item); err != nil {
		t.Fatal("worker did not use selected connection", err)
	}
}
