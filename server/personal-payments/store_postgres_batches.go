package main

import (
	"context"
	"encoding/json"
	"errors"
	"time"

	"github.com/jackc/pgx/v5"
)

func (s *postgresStore) withInstallation(ctx context.Context, in installation, batchID string, fn func(pgx.Tx) error) (batchView, error) {
	var view batchView
	err := pgx.BeginFunc(ctx, s.pool, func(tx pgx.Tx) error {
		if err := verifyInstallation(ctx, tx, in, true); err != nil {
			return err
		}
		if fn != nil {
			if err := fn(tx); err != nil {
				return err
			}
		}
		var err error
		view, err = readBatch(ctx, tx, in.ID, batchID)
		return err
	})
	if err != nil {
		return batchView{}, err
	}
	return view, nil
}

func readBatch(ctx context.Context, tx pgx.Tx, installationID, batchID string) (batchView, error) {
	var row batchView
	var data []byte
	err := tx.QueryRow(ctx, `SELECT id::text,state,decision FROM financepro.rehearsal_batches
        WHERE installation_id=$1 AND id=$2`, installationID, batchID).Scan(&row.ID, &row.State, &data)
	if errors.Is(err, pgx.ErrNoRows) {
		return batchView{}, ErrNotFound
	}
	if err != nil {
		return batchView{}, err
	}
	if data != nil {
		if err = json.Unmarshal(data, &row.Decision); err != nil {
			return batchView{}, err
		}
	}
	return row, nil
}

func (s *postgresStore) Get(ctx context.Context, in installation, batchID string) (batchView, error) {
	return s.withInstallation(ctx, in, batchID, nil)
}

func (s *postgresStore) Submit(ctx context.Context, in installation, batchID string, req batchInput) (batchView, error) {
	return s.withInstallation(ctx, in, batchID, func(tx pgx.Tx) error {
		var original batchInput
		err := tx.QueryRow(ctx, `SELECT fixture,original_context_version,COALESCE(original_record_id::text,'')
            FROM financepro.rehearsal_batches WHERE installation_id=$1 AND id=$2`, in.ID, batchID).
			Scan(&original.Fixture, &original.ContextVersion, &original.ExistingRecordID)
		if err == nil {
			if req != original {
				return ErrConflict
			}
			return nil
		}
		if !errors.Is(err, pgx.ErrNoRows) {
			return err
		}
		_, err = tx.Exec(ctx, `INSERT INTO financepro.rehearsal_batches
            (installation_id,id,fixture,original_context_version,original_record_id,context_version,existing_record_id)
            VALUES ($1,$2,$3,$4,NULLIF($5,'')::uuid,$4,NULLIF($5,'')::uuid)`, in.ID, batchID, req.Fixture, req.ContextVersion, req.ExistingRecordID)
		if isDuplicate(err) {
			return ErrConflict
		}
		return err
	})
}

func (s *postgresStore) Claim(ctx context.Context, lease time.Duration) (workItem, error) {
	var item workItem
	if lease.Microseconds() < 1 {
		return item, errors.New("invalid job lease")
	}
	err := s.pool.QueryRow(ctx, `WITH candidate AS (
            SELECT installation_id,id FROM financepro.rehearsal_batches
            WHERE state='queued' OR (state='running' AND lease_until<=clock_timestamp())
            ORDER BY created_at,id FOR UPDATE SKIP LOCKED LIMIT 1
        ) UPDATE financepro.rehearsal_batches AS batch
        SET state='running',fence=batch.fence+1,lease_until=clock_timestamp()+$1::bigint*interval '1 microsecond'
        FROM candidate WHERE (batch.installation_id,batch.id)=(candidate.installation_id,candidate.id)
        RETURNING batch.installation_id::text,batch.id::text,batch.fixture,batch.context_version,
            COALESCE(batch.existing_record_id::text,''),batch.fence`, lease.Microseconds()).
		Scan(&item.InstallationID, &item.BatchID, &item.Input.Fixture, &item.Input.ContextVersion, &item.Input.ExistingRecordID, &item.Fence)
	if errors.Is(err, pgx.ErrNoRows) {
		return workItem{}, ErrNotFound
	}
	return item, err
}

func (s *postgresStore) Complete(ctx context.Context, item workItem, result decision) error {
	data, err := json.Marshal(result)
	if err != nil {
		return err
	}
	tag, err := s.pool.Exec(ctx, `UPDATE financepro.rehearsal_batches SET state='ready',lease_until=NULL,decision=$4
        WHERE installation_id=$1 AND id=$2 AND state='running' AND fence=$3 AND lease_until>clock_timestamp()
        AND context_version=$5`, item.InstallationID, item.BatchID, item.Fence, data, result.ContextVersion)
	if err != nil {
		return err
	}
	if tag.RowsAffected() != 1 {
		return ErrConflict
	}
	return nil
}
