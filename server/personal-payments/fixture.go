package main

import (
	"context"
	"crypto/rand"
	"encoding/hex"
	"errors"
	"log"
	"strings"
	"time"
)

const fixtureName = "coffee-pair-v1"

// This fixture has no text input. Only these two synthetic events are eligible for a result.
type fixtureEvent struct{ ID, Channel, Body string }

func coffeePair() [2]fixtureEvent {
	return [2]fixtureEvent{
		{"coffee-sms", "sms", "Demo Bank: 150.00 TRY settled at Ada Kahve. Reference EXAMPLE-COFFEE-01."},
		{"coffee-push", "notification", "Demo Bank: Ada Kahve purchase completed, TRY 150.00. Reference EXAMPLE-COFFEE-01."},
	}
}

func validID(id string) bool {
	if len(id) != 36 || id[8] != '-' || id[13] != '-' || id[18] != '-' || id[23] != '-' || strings.ToLower(id) != id {
		return false
	}
	raw := strings.ReplaceAll(id, "-", "")
	if len(raw) != 32 || raw == strings.Repeat("0", 32) {
		return false
	}
	_, err := hex.DecodeString(raw)
	return err == nil
}

func newID() (string, error) {
	var b [16]byte
	if _, err := rand.Read(b[:]); err != nil {
		return "", err
	}
	b[6] = (b[6] & 0x0f) | 0x40
	b[8] = (b[8] & 0x3f) | 0x80
	s := hex.EncodeToString(b[:])
	return s[:8] + "-" + s[8:12] + "-" + s[12:16] + "-" + s[16:20] + "-" + s[20:], nil
}

func interpretFixture(input batchInput) (decision, error) {
	if input.Fixture != fixtureName || !validContext(input.ContextVersion, input.ExistingRecordID) {
		return decision{}, errBadRequest
	}
	id, err := newID()
	if err != nil {
		return decision{}, err
	}
	events := coffeePair()
	result := decision{ID: id, ContextVersion: input.ContextVersion, Action: "create", AmountMinor: 15000,
		Currency: "TRY", Kind: "EXPENSE", Party: "Ada Kahve", CategoryID: "category_coffee",
		EvidenceIDs: []string{events[0].ID, events[1].ID}}
	if input.ExistingRecordID != "" {
		result.Action = "attach"
		result.TargetRecordID = input.ExistingRecordID
	}
	return result, nil
}

func processOne(ctx context.Context, store paymentStore) error {
	job, err := store.Claim(ctx, 30*time.Second)
	if err != nil {
		return err
	}
	result, err := interpretFixture(job.Input)
	if err != nil {
		return err
	}
	return store.Complete(ctx, job, result)
}

func runWorker(ctx context.Context, store paymentStore, wake <-chan struct{}) {
	ticker := time.NewTicker(2 * time.Second)
	defer ticker.Stop()
	for {
		attempt, cancel := context.WithTimeout(ctx, 10*time.Second)
		err := processOne(attempt, store)
		cancel()
		if ctx.Err() != nil {
			return
		}
		if err == nil {
			continue
		}
		if !errors.Is(err, ErrNotFound) && !errors.Is(err, ErrConflict) {
			log.Print("capture worker will retry after a storage error")
		}
		select {
		case <-ctx.Done():
			return
		case <-wake:
		case <-ticker.C:
		}
	}
}
