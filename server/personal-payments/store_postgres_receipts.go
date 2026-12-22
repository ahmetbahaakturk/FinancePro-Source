package main

import (
	"context"
	"errors"

	"github.com/jackc/pgx/v5"
)

func (s *postgresStore) Receipt(ctx context.Context, in installation, batchID, decisionID string, req receiptInput) (batchView, error) {
	return s.withInstallation(ctx, in, batchID, func(tx pgx.Tx) error {
		// A replay of an older stale receipt must not invalidate a later ready or applied decision.
		var previous receiptInput
		err := tx.QueryRow(ctx, `SELECT status,context_version,COALESCE(existing_record_id::text,'')
            FROM financepro.rehearsal_receipts WHERE installation_id=$1 AND batch_id=$2 AND decision_id=$3`,
			in.ID, batchID, decisionID).Scan(&previous.Status, &previous.ContextVersion, &previous.ExistingRecordID)
		if err == nil {
			if previous != req {
				return ErrConflict
			}
			return nil
		}
		if !errors.Is(err, pgx.ErrNoRows) {
			return err
		}

		current, err := readBatch(ctx, tx, in.ID, batchID)
		if err != nil {
			return err
		}
		if current.State != "ready" || current.Decision == nil || current.Decision.ID != decisionID {
			return ErrConflict
		}
		if err := updateForReceipt(ctx, tx, in.ID, batchID, current.Decision.ContextVersion, req); err != nil {
			return err
		}
		_, err = tx.Exec(ctx, `INSERT INTO financepro.rehearsal_receipts
            (installation_id,batch_id,decision_id,status,context_version,existing_record_id)
            VALUES($1,$2,$3,$4,$5,NULLIF($6,'')::uuid)`, in.ID, batchID, decisionID, req.Status, req.ContextVersion, req.ExistingRecordID)
		return err
	})
}

func updateForReceipt(ctx context.Context, tx pgx.Tx, installationID, batchID string, currentVersion int64, req receiptInput) error {
	switch req.Status {
	case "applied":
		if req.ContextVersion < currentVersion || req.ExistingRecordID != "" {
			return ErrConflict
		}
		_, err := tx.Exec(ctx, `UPDATE financepro.rehearsal_batches SET state='acknowledged'
            WHERE installation_id=$1 AND id=$2`, installationID, batchID)
		return err
	case "stale":
		if req.ContextVersion <= currentVersion {
			return ErrConflict
		}
		_, err := tx.Exec(ctx, `UPDATE financepro.rehearsal_batches
            SET state='queued',context_version=$3,existing_record_id=NULLIF($4,'')::uuid,decision=NULL
            WHERE installation_id=$1 AND id=$2`, installationID, batchID, req.ContextVersion, req.ExistingRecordID)
		return err
	default:
		return ErrConflict
	}
}
