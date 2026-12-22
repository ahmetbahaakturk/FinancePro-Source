package main

import (
	"context"
	"errors"
	"time"
)

var (
	ErrConflict  = errors.New("conflict")
	ErrNotFound  = errors.New("not found")
	ErrForbidden = errors.New("forbidden")
)

// The caller supplies a SHA-256 digest of a random 256-bit installation credential.
type installation struct {
	OwnerID      string
	ID           string
	SecretDigest []byte
}

type batchInput struct {
	Fixture          string `json:"fixture"`
	ContextVersion   int64  `json:"context_version"`
	ExistingRecordID string `json:"existing_record_id,omitempty"`
}

type decision struct {
	ID             string   `json:"id"`
	ContextVersion int64    `json:"context_version"`
	Action         string   `json:"action"`
	TargetRecordID string   `json:"target_record_id,omitempty"`
	AmountMinor    int64    `json:"amount_minor"`
	Currency       string   `json:"currency"`
	Kind           string   `json:"kind"`
	Party          string   `json:"party"`
	CategoryID     string   `json:"category_id"`
	EvidenceIDs    []string `json:"evidence_ids"`
}

type batchView struct {
	ID       string    `json:"batch_id"`
	State    string    `json:"state"` // queued, running, ready, acknowledged
	Decision *decision `json:"decision,omitempty"`
}

type receiptInput struct {
	Status           string `json:"status"` // applied, stale
	ContextVersion   int64  `json:"context_version"`
	ExistingRecordID string `json:"existing_record_id,omitempty"`
}

type workItem struct {
	InstallationID string
	BatchID        string
	Input          batchInput
	Fence          int64
}

type paymentStore interface {
	Register(context.Context, installation) error
	Verify(context.Context, installation) error
	Submit(context.Context, installation, string, batchInput) (batchView, error)
	Get(context.Context, installation, string) (batchView, error)
	Receipt(context.Context, installation, string, string, receiptInput) (batchView, error)
	// Claim returns ErrNotFound when no work is available. The lease fences late workers.
	Claim(context.Context, time.Duration) (workItem, error)
	Complete(context.Context, workItem, decision) error
}
