package main

import (
	"encoding/hex"
	"slices"
	"strings"

	"golang.org/x/text/currency"
)

const maxLiveEvents = 12
const maxLivePrior = 32
const maxLiveRequest = 32768

type liveMoney struct {
	Amount   int64  `json:"amount_minor"`
	Currency string `json:"currency"`
}

type liveSignals struct {
	Clues     []string    `json:"clues"`
	Amounts   []liveMoney `json:"amounts"`
	Reference *string     `json:"reference"`
}
type liveEvent struct {
	ID       string      `json:"id"`
	Revision int64       `json:"revision"`
	Channel  string      `json:"channel"`
	Received int64       `json:"received_at_ms"`
	Source   string      `json:"source_id"`
	Signals  liveSignals `json:"signals"`
}
type livePrior struct {
	ID   string `json:"id"`
	Kind string `json:"kind"`
	liveMoney
	Received  int64   `json:"received_at_ms"`
	Reference *string `json:"reference"`
}
type liveInput struct {
	Events []liveEvent `json:"events"`
	Prior  []livePrior `json:"prior"`
}
type liveGroup struct {
	EventIDs []string `json:"event_ids"`
	Action   string   `json:"action"`
	Kind     string   `json:"kind"`
	liveMoney
	Target   *string `json:"target"`
	Category string  `json:"category"`
}
type liveDecision struct {
	Groups []liveGroup `json:"groups"`
}

var liveClues = []string{"purchase", "credit", "debit", "transfer", "own", "refund", "salary", "completed", "pending", "declined", "balance", "fee"}

func validDigest(s string) bool {
	if len(s) != 64 || strings.ToLower(s) != s {
		return false
	}
	_, err := hex.DecodeString(s)
	return err == nil
}
func validMoney(m liveMoney) bool {
	if m.Amount <= 0 || m.Amount > 999_999_999_999_999 || len(m.Currency) != 3 || strings.ToUpper(m.Currency) != m.Currency {
		return false
	}
	u, err := currency.ParseISO(m.Currency)
	return err == nil && u.String() == m.Currency && m.Currency != "XXX" && m.Currency != "XTS"
}
func validMoment(ms int64) bool { return ms >= 946684800000 && ms <= 4102444800000 }
func validRef(ref *string) bool { return ref == nil || validDigest(*ref) }

func (b liveInput) valid() bool {
	if len(b.Events) < 1 || len(b.Events) > maxLiveEvents || b.Prior == nil || len(b.Prior) > maxLivePrior {
		return false
	}
	ids := map[string]bool{}
	for _, e := range b.Events {
		s := e.Signals
		if !validID(e.ID) || ids[e.ID] || e.Revision < 1 || e.Revision > 1<<31-1 || (e.Channel != "sms" && e.Channel != "bank_push") || !validMoment(e.Received) || !validDigest(e.Source) || !validRef(s.Reference) {
			return false
		}
		ids[e.ID] = true
		if len(s.Clues) < 1 || len(s.Clues) > len(liveClues) || len(s.Amounts) < 1 || len(s.Amounts) > 4 {
			return false
		}
		for i, c := range s.Clues {
			if !slices.Contains(liveClues, c) || slices.Contains(s.Clues[:i], c) {
				return false
			}
		}
		for _, m := range s.Amounts {
			if !validMoney(m) {
				return false
			}
		}
	}
	for _, p := range b.Prior {
		if !validID(p.ID) || ids[p.ID] || !slices.Contains([]string{"income", "expense", "transfer"}, p.Kind) || !validMoney(p.liveMoney) || !validMoment(p.Received) || !validRef(p.Reference) {
			return false
		}
		ids[p.ID] = true
	}
	return true
}

func (b liveInput) event(id string) *liveEvent {
	for i := range b.Events {
		if b.Events[i].ID == id {
			return &b.Events[i]
		}
	}
	return nil
}
