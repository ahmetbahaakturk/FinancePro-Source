package main

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"strings"
	"time"

	"github.com/jackc/pgx/v5"
)

type modelOption struct {
	ID   string `json:"id"`
	Name string `json:"name"`
}
type modelProvider struct {
	ID     string        `json:"id"`
	Name   string        `json:"name"`
	Models []modelOption `json:"models"`
}

var providerCatalog = []modelProvider{
	{"openai", "OpenAI (ChatGPT)", []modelOption{{"gpt-6.2-sol", "GPT-6.2 Sol"}, {"gpt-6-luna", "GPT-6 Luna"}}},
	{"anthropic", "Anthropic (Claude)", []modelOption{{"claude-haiku-5-5", "Claude Haiku 5.5"}, {"claude-sonnet-5-5", "Claude Sonnet 5.5"}}},
	{"openrouter", "OpenRouter", []modelOption{{"openai/gpt-6-luna", "GPT-6 Luna"}, {"anthropic/claude-sonnet-5.5", "Claude Sonnet 5.5"}}},
}

func supportedProviderModel(provider, model string) bool {
	for _, p := range providerCatalog {
		if p.ID == provider {
			for _, m := range p.Models {
				if m.ID == model {
					return true
				}
			}
		}
	}
	return false
}

type modelConnection struct {
	Provider string `json:"provider"`
	Model    string `json:"model"`
	Revision int64  `json:"revision"`
	key      string
}
type managedOpenAI struct {
	ownerID string
	key     string
}

func (m managedOpenAI) keyFor(owner string) string {
	if m.ownerID == "" || m.ownerID != owner {
		return ""
	}
	return m.key
}

type providerSettings struct {
	db      *postgresStore
	cipher  *queueEncryption
	managed managedOpenAI
	client  *http.Client
}

func newProviderSettings(db *postgresStore, cipher *queueEncryption, managed managedOpenAI) *providerSettings {
	return &providerSettings{db, cipher, managed, &http.Client{Timeout: 44 * time.Second, CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}}
}
func providerLabel(owner string, c modelConnection) []byte {
	return []byte("provider-key/v1/" + owner + "/" + c.Provider + "/" + c.Model)
}
func (s *providerSettings) active(ctx context.Context, owner string) (modelConnection, error) {
	var c modelConnection
	var sealed []byte
	err := s.db.pool.QueryRow(ctx, `SELECT provider,model,key_ciphertext,revision FROM financepro.provider_connections WHERE owner_id=$1`, owner).Scan(&c.Provider, &c.Model, &sealed, &c.Revision)
	if errors.Is(err, pgx.ErrNoRows) {
		return modelConnection{Provider: "openai", Model: liveProfile.model, key: s.managed.keyFor(owner)}, nil
	}
	if err != nil {
		return c, err
	}
	key, err := s.cipher.Open(nil, nil, sealed, providerLabel(owner, c))
	if err != nil {
		return c, err
	}
	c.key = string(key)
	if c.Provider == "openai" && c.key == "" {
		c.key = s.managed.keyFor(owner)
	}
	return c, nil
}
func (s *providerSettings) activate(ctx context.Context, inst installation, c modelConnection) error {
	key := c.key
	// Keep operator-managed key rotation working when the existing VPS credential is selected.
	if c.Provider == "openai" && key == s.managed.keyFor(inst.OwnerID) {
		key = ""
	}
	sealed := s.cipher.Seal(nil, nil, []byte(key), providerLabel(inst.OwnerID, c))
	return pgx.BeginFunc(ctx, s.db.pool, func(tx pgx.Tx) error {
		if err := verifyInstallation(ctx, tx, inst, true); err != nil {
			return err
		}
		// Distinct installations of one owner may finish testing at the same time.
		var updated int64
		var err error
		if c.Revision == 0 {
			err = tx.QueryRow(ctx, `INSERT INTO financepro.provider_connections(owner_id,provider,model,key_ciphertext,revision)
                VALUES($1,$2,$3,$4,1) ON CONFLICT(owner_id) DO NOTHING RETURNING revision`,
				inst.OwnerID, c.Provider, c.Model, sealed).Scan(&updated)
		} else {
			err = tx.QueryRow(ctx, `UPDATE financepro.provider_connections SET provider=$2,model=$3,key_ciphertext=$4,revision=revision+1
                WHERE owner_id=$1 AND revision=$5 RETURNING revision`,
				inst.OwnerID, c.Provider, c.Model, sealed, c.Revision).Scan(&updated)
		}
		if errors.Is(err, pgx.ErrNoRows) {
			return ErrConflict
		}
		return err
	})
}
func (a *api) providerOptions(w http.ResponseWriter, r *http.Request, i installation) error {
	if a.providers == nil {
		return errAuthUnavailable
	}
	active, err := a.providers.active(r.Context(), i.OwnerID)
	if err != nil {
		return err
	}
	w.Header().Set("Content-Type", "application/json")
	return json.NewEncoder(w).Encode(map[string]any{"catalog": providerCatalog, "active": active, "has_key": active.key != ""})
}

func (a *api) connectProvider(w http.ResponseWriter, r *http.Request, i installation) error {
	if a.providers == nil {
		return errAuthUnavailable
	}
	var in struct {
		Provider string `json:"provider"`
		Model    string `json:"model"`
		Key      string `json:"key"`
		Revision *int64 `json:"revision"`
	}
	if decode(w, r, &in) != nil || !supportedProviderModel(in.Provider, in.Model) || in.Revision == nil {
		return errBadRequest
	}
	current, err := a.providers.active(r.Context(), i.OwnerID)
	if err != nil {
		return err
	}
	if current.Revision != *in.Revision {
		return ErrConflict
	}
	key := strings.TrimSpace(in.Key)
	if key == "" && in.Provider == current.Provider {
		key = current.key
	}
	if key == "" || len(key) > 512 || strings.IndexFunc(key, func(r rune) bool { return r < 33 || r > 126 }) >= 0 {
		return errBadRequest
	}
	candidate := modelConnection{in.Provider, in.Model, current.Revision, key}
	if err := probeConnection(r.Context(), a.providers.client, candidate); err != nil {
		return err
	}
	if err = a.providers.activate(r.Context(), i, candidate); err != nil {
		return err
	}
	candidate.Revision++
	w.Header().Set("Content-Type", "application/json")
	return json.NewEncoder(w).Encode(candidate)
}

func probeConnection(ctx context.Context, client *http.Client, candidate modelConnection) error {
	// Exercise the exact extraction protocol with a synthetic payment, without touching the owner's queue or ledger.
	sample := messageInput{Events: []messageEvent{{ID: "f54d34c2-7b44-4ee7-89ac-5212519fbe91", Channel: "sms", Revision: 1, Received: 1780000000000, Message: "Demo Market: card purchase of 12.34 USD completed."}}, Rules: []merchantAlias{}}
	d, err := interpretNoticesAt(ctx, client, candidate, sample)
	if err != nil {
		return err
	}
	d, err = sample.checked(d)
	if err != nil || len(d.Groups) != 1 || d.Groups[0].Kind != "expense" || d.Groups[0].Amount != 1234 || d.Groups[0].Currency != "USD" {
		return errProviderFormat
	}
	return nil
}
