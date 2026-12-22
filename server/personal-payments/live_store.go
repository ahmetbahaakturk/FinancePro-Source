package main

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"time"

	"github.com/jackc/pgx/v5"
)

var errLiveBusy = errors.New("live decision in progress")
var errLiveQuota = errors.New("daily model request quota reached")

type liveLease struct {
	Fence   int64
	Cached  *liveDecision
	Sealed  []byte
	Pending []byte
}
type liveStore interface {
	leaseLive(context.Context, installation, string, []byte) (liveLease, error)
	finishLive(context.Context, installation, string, int64, liveDecision) error
}

func (s *postgresStore) checkLiveSchema(ctx context.Context) error {
	var allowed bool
	err := s.pool.QueryRow(ctx, `SELECT
		has_table_privilege(current_user,'financepro.live_batches','SELECT') AND
		has_table_privilege(current_user,'financepro.live_batches','INSERT') AND
		has_table_privilege(current_user,'financepro.live_batches','UPDATE') AND
		has_column_privilege(current_user,'financepro.live_batches','delivery_position','UPDATE') AND
		has_table_privilege(current_user,'financepro.provider_connections','SELECT') AND
		has_table_privilege(current_user,'financepro.provider_connections','INSERT') AND
		has_table_privilege(current_user,'financepro.provider_connections','UPDATE')`).Scan(&allowed)
	if err != nil {
		return err
	}
	if !allowed {
		return ErrForbidden
	}
	return nil
}

func (s *postgresStore) leaseLive(ctx context.Context, inst installation, id string, digest []byte) (liveLease, error) {
	var lease liveLease
	err := pgx.BeginFunc(ctx, s.pool, func(tx pgx.Tx) error {
		if err := verifyInstallation(ctx, tx, inst, true); err != nil {
			return err
		}
		var prev, data []byte
		var busy bool
		var daily int
		err := tx.QueryRow(ctx, `SELECT events_digest,decision,pending_message,lease_until>clock_timestamp(),
			CASE WHEN attempt_day=(now() AT TIME ZONE 'UTC')::date THEN attempts_today ELSE 0 END
			FROM financepro.live_batches WHERE installation_id=$1 AND id=$2`, inst.ID, id).Scan(&prev, &data, &lease.Pending, &busy, &daily)
		if err != nil && !errors.Is(err, pgx.ErrNoRows) {
			return err
		}
		if err == nil {
			if !bytes.Equal(prev, digest) {
				return ErrConflict
			}
			if data != nil {
				var envelope struct {
					Sealed []byte `json:"sealed"`
				}
				if err := json.Unmarshal(data, &envelope); err != nil {
					return err
				}
				if len(envelope.Sealed) > 0 {
					lease.Sealed = envelope.Sealed
					return nil
				}
				var d liveDecision
				if err := json.Unmarshal(data, &d); err != nil {
					return err
				}
				lease.Cached = &d
				return nil
			}
			if busy {
				return errLiveBusy
			}
			if daily >= 3 {
				return errLiveQuota
			}
		}
		var attempts int
		if err = tx.QueryRow(ctx, `SELECT COALESCE(sum(attempts_today),0) FROM financepro.live_batches
			WHERE installation_id=$1 AND attempt_day=(now() AT TIME ZONE 'UTC')::date`, inst.ID).Scan(&attempts); err != nil {
			return err
		}
		if attempts >= 100 {
			return errLiveQuota
		}
		return tx.QueryRow(ctx, `INSERT INTO financepro.live_batches AS b
			(installation_id,id,events_digest,fence,lease_until,attempt_day,attempts_today)
			VALUES ($1,$2,$3,1,clock_timestamp()+interval '60 seconds',(now() AT TIME ZONE 'UTC')::date,1)
			ON CONFLICT(installation_id,id) DO UPDATE SET fence=b.fence+1,lease_until=EXCLUDED.lease_until,
			attempt_day=EXCLUDED.attempt_day,attempts_today=$4 RETURNING fence`, inst.ID, id, digest, daily+1).Scan(&lease.Fence)
	})
	return lease, err
}

func (s *postgresStore) finishLive(ctx context.Context, inst installation, id string, fence int64, d liveDecision) error {
	// The immutable device events carry all amounts. Persist only operations and opaque links
	// so a lost response can be reconstructed without storing money, time or source messages.
	groups := make([]liveGroup, len(d.Groups))
	copy(groups, d.Groups)
	for i := range groups {
		groups[i].liveMoney = liveMoney{}
	}
	payload, err := json.Marshal(liveDecision{Groups: groups})
	if err != nil {
		return err
	}
	return s.writeLiveReceipt(ctx, inst, id, fence, payload)
}

func (s *postgresStore) writeLiveReceipt(ctx context.Context, inst installation, id string, fence int64, payload []byte) error {
	return pgx.BeginFunc(ctx, s.pool, func(tx pgx.Tx) error {
		if err := verifyInstallation(ctx, tx, inst, true); err != nil {
			return err
		}
		tag, err := tx.Exec(ctx, `UPDATE financepro.live_batches SET decision=$4::jsonb,pending_message=NULL,lease_until='-infinity',
		delivery_position=CASE WHEN $4::jsonb ? 'delivery' THEN `+nextPositionSQL+` END
		WHERE installation_id=$1 AND id=$2 AND fence=$3 AND decision IS NULL AND lease_until>clock_timestamp()`, inst.ID, id, fence, payload)
		if err != nil {
			return err
		}
		if tag.RowsAffected() != 1 {
			return errLiveBusy
		}
		return nil
	})
}

func hydrateLive(d *liveDecision, in liveInput) error {
	for i, g := range d.Groups {
		if g.Action == "pending" || g.Action == "ignore" {
			continue
		}
		if len(g.EventIDs) == 0 {
			return errLiveResult
		}
		e := in.event(g.EventIDs[0])
		if e == nil || len(e.Signals.Amounts) != 1 {
			return errLiveResult
		}
		d.Groups[i].liveMoney = e.Signals.Amounts[0]
	}
	return nil
}

func utcQuotaDelay(now time.Time) int {
	now = now.UTC()
	next := time.Date(now.Year(), now.Month(), now.Day()+1, 0, 0, 0, 0, time.UTC)
	return int(next.Sub(now)/time.Second) + 1
}
