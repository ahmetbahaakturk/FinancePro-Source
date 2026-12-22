package main

import (
	"context"
	"crypto/hmac"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"net/http"
	"strconv"
	"strings"

	"github.com/jackc/pgx/v5"
)

// Store just the verified accounting result and source identifiers needed to rebuild a ledger.
type deliveryHeader struct {
	ID       string `json:"id"`
	Revision int64  `json:"revision"`
	Channel  string `json:"channel"`
	Received int64  `json:"received_at_ms"`
	Source   string `json:"source_id"`
}
type deliveryResult struct {
	Events []deliveryHeader `json:"events"`
	Groups []messageGroup   `json:"groups"`
}
type deliveryPage struct {
	Pending  int64           `json:"pending"`
	Position int64           `json:"position,omitempty"`
	Batch    string          `json:"batch_id,omitempty"`
	Result   *deliveryResult `json:"result,omitempty"`
	sealed   []byte
}

func (m *messageService) sealDelivery(label []byte, in messageInput, d messageDecision) ([]byte, error) {
	headers := make([]deliveryHeader, 0, len(in.Events))
	for _, e := range in.Events {
		headers = append(headers, deliveryHeader{e.ID, e.Revision, e.Channel, e.Received, e.Source})
	}
	groups := append([]messageGroup(nil), d.Groups...)
	for i, g := range groups {
		groups[i].AmountQuote = ""
		if g.Reference != "" {
			mac := hmac.New(sha256.New, m.queue.referenceKey)
			mac.Write([]byte(strings.ToLower(g.Reference)))
			groups[i].Reference = hex.EncodeToString(mac.Sum(nil))
		}
	}
	body, err := json.Marshal(deliveryResult{headers, groups})
	if err != nil {
		return nil, err
	}
	return m.queue.Seal(nil, nil, body, append([]byte("results/v1/"), label...)), nil
}

func (a *api) messageResults(w http.ResponseWriter, r *http.Request, inst installation) error {
	after, err := strconv.ParseInt(r.PathValue("after"), 10, 64)
	if err != nil || after < 0 {
		return errBadRequest
	}
	if a.messages == nil {
		return errAuthUnavailable
	}
	page, err := a.messages.store.deliveryPage(r.Context(), inst, after)
	if err != nil {
		return err
	}
	if len(page.sealed) > 0 {
		body, err := a.messages.queue.Open(nil, nil, page.sealed, []byte("results/v1/"+inst.OwnerID+"/"+inst.ID+"/"+page.Batch))
		if err != nil {
			return err
		}
		page.Result = &deliveryResult{}
		if err = json.Unmarshal(body, page.Result); err != nil {
			return err
		}
	}
	w.Header().Set("Content-Type", "application/json")
	return json.NewEncoder(w).Encode(page)
}

func (s *postgresStore) deliveryPage(ctx context.Context, inst installation, after int64) (page deliveryPage, err error) {
	err = pgx.BeginFunc(ctx, s.pool, func(tx pgx.Tx) error {
		if err := verifyInstallation(ctx, tx, inst, true); err != nil {
			return err
		}
		if err := tx.QueryRow(ctx, `SELECT COALESCE(SUM(GREATEST(notice_count,1)),0)
			FROM financepro.live_batches WHERE installation_id=$1 AND pending_message IS NOT NULL`, inst.ID).Scan(&page.Pending); err != nil {
			return err
		}
		err := tx.QueryRow(ctx, `SELECT id,delivery_position,decode(decision->>'delivery','base64')
			FROM financepro.live_batches WHERE installation_id=$1 AND delivery_position>$2 ORDER BY delivery_position LIMIT 1`, inst.ID, after).Scan(&page.Batch, &page.Position, &page.sealed)
		if errors.Is(err, pgx.ErrNoRows) {
			return nil
		}
		return err
	})
	return
}

// Call under the installation row lock so a newer cursor cannot commit ahead of an older result.
const nextPositionSQL = `(SELECT COALESCE(MAX(delivery_position),0)+1 FROM financepro.live_batches WHERE installation_id=$1)`

func (s *postgresStore) promoteMessage(ctx context.Context, inst installation, id string, sealed []byte) error {
	return pgx.BeginFunc(ctx, s.pool, func(tx pgx.Tx) error {
		if err := verifyInstallation(ctx, tx, inst, true); err != nil {
			return err
		}
		_, err := tx.Exec(ctx, `UPDATE financepro.live_batches SET delivery_position=`+nextPositionSQL+`,
			decision=decision||jsonb_build_object('delivery',encode($3::bytea,'base64'))
			WHERE installation_id=$1 AND id=$2 AND decision ? 'sealed' AND delivery_position IS NULL`, inst.ID, id, sealed)
		return err
	})
}
