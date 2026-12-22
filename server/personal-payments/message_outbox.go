package main

import (
	"bytes"
	"context"
	"crypto/aes"
	"crypto/cipher"
	"crypto/hmac"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"time"

	"github.com/jackc/pgx/v5"
)

// The installation's derived receipt key can seal a result, but cannot authenticate as the phone.
type queuedMessage struct {
	Input      messageInput `json:"input"`
	ReceiptKey []byte       `json:"receipt_key"`
}

type queueEncryption struct {
	cipher.AEAD
	referenceKey []byte
}

func newQueueCipher(encoded string) (*queueEncryption, error) {
	root, err := base64.StdEncoding.Strict().DecodeString(encoded)
	if err != nil || len(root) != 32 {
		return nil, errors.New("invalid message queue key")
	}
	mac := hmac.New(sha256.New, root)
	mac.Write([]byte("financepro/payment-queue/v1"))
	aead, err := aesEnvelope(mac.Sum(nil))
	if err != nil {
		return nil, err
	}
	mac.Reset()
	mac.Write([]byte("financepro/payment-reference/v1"))
	return &queueEncryption{aead, mac.Sum(nil)}, nil
}

func aesEnvelope(key []byte) (cipher.AEAD, error) {
	block, err := aes.NewCipher(key)
	if err != nil {
		return nil, err
	}
	return cipher.NewGCMWithRandomNonce(block)
}

type pendingMessageID struct {
	inst   installation
	id     string
	digest []byte
}

// Commit before acquiring a model-call lease, including when the daily budget is already exhausted.
func (s *postgresStore) stageMessage(ctx context.Context, inst installation, id string, digest, pending []byte, count int) ([]byte, error) {
	var legacy []byte
	err := pgx.BeginFunc(ctx, s.pool, func(tx pgx.Tx) error {
		if err := verifyInstallation(ctx, tx, inst, true); err != nil {
			return err
		}
		_, err := tx.Exec(ctx, `INSERT INTO financepro.live_batches
			(installation_id,id,events_digest,attempt_day,pending_message,notice_count)
			VALUES($1,$2,$3,(now() AT TIME ZONE 'UTC')::date,$4,$5) ON CONFLICT DO NOTHING`, inst.ID, id, digest, pending, count)
		if err != nil {
			return err
		}
		var previous []byte
		var needsPayload bool
		var oldReceipt []byte
		err = tx.QueryRow(ctx, `SELECT events_digest,decision IS NULL AND pending_message IS NULL,CASE WHEN delivery_position IS NULL THEN decision->>'sealed' END
			FROM financepro.live_batches WHERE installation_id=$1 AND id=$2 FOR UPDATE`, inst.ID, id).Scan(&previous, &needsPayload, &oldReceipt)
		if err != nil {
			return err
		}
		if !bytes.Equal(previous, digest) {
			return ErrConflict
		}
		if len(oldReceipt) > 0 {
			legacy, err = base64.StdEncoding.DecodeString(string(oldReceipt))
			if err != nil {
				return err
			}
		}
		if needsPayload {
			// An installation can retry a batch first attempted on the pre-outbox server.
			_, err = tx.Exec(ctx, `UPDATE financepro.live_batches SET pending_message=$3,notice_count=$4 WHERE installation_id=$1 AND id=$2`, inst.ID, id, pending, count)
		}
		return err
	})
	return legacy, err
}

// Discovery does not reserve work. The foreground and background paths share the same fenced lease.
func (s *postgresStore) nextMessage(ctx context.Context) (pendingMessageID, error) {
	var item pendingMessageID
	err := s.pool.QueryRow(ctx, `SELECT i.owner_id,i.id,i.secret_digest,b.id,b.events_digest
		FROM financepro.live_batches b JOIN financepro.rehearsal_installations i ON i.id=b.installation_id
		WHERE b.pending_message IS NOT NULL AND b.decision IS NULL AND b.lease_until<=clock_timestamp()
		AND (b.attempt_day<>(now() AT TIME ZONE 'UTC')::date OR b.attempts_today<3)
		AND (SELECT COALESCE(sum(d.attempts_today),0) FROM financepro.live_batches d WHERE
			d.installation_id=i.id AND d.attempt_day=(now() AT TIME ZONE 'UTC')::date)<100
		ORDER BY b.lease_until,b.id LIMIT 1`).
		Scan(&item.inst.OwnerID, &item.inst.ID, &item.inst.SecretDigest, &item.id, &item.digest)
	return item, err
}

func (m *messageService) classifyQueued(ctx context.Context, item pendingMessageID) ([]byte, error) {
	var selected modelConnection
	if m.providers != nil {
		var err error
		selected, err = m.providers.active(ctx, item.inst.OwnerID)
		if err != nil {
			return nil, err
		}
		// A newly installed service can wait for configuration without consuming model attempts.
		if selected.key == "" {
			return nil, errProviderKey
		}
	}
	lease, err := m.store.leaseLive(ctx, item.inst, item.id, item.digest)
	if err != nil {
		return nil, err
	}
	if len(lease.Sealed) > 0 {
		return lease.Sealed, nil
	}
	if len(lease.Pending) == 0 || lease.Cached != nil {
		return nil, ErrConflict
	}
	label := []byte(item.inst.OwnerID + "/" + item.inst.ID + "/" + item.id)
	body, err := m.queue.Open(nil, nil, lease.Pending, label)
	if err != nil {
		return nil, err
	}
	var job queuedMessage
	if err = json.Unmarshal(body, &job); err != nil {
		return nil, err
	}
	key, err := aesEnvelope(job.ReceiptKey)
	if err != nil {
		return nil, err
	}
	var d messageDecision
	if m.providers != nil {
		d, err = interpretNoticesAt(ctx, m.providers.client, selected, job.Input)
	} else if m.interpret != nil {
		d, err = m.interpret(ctx, job.Input)
	} else {
		return nil, errProvider
	}
	if err != nil {
		return nil, err
	}
	d, err = job.Input.checked(d)
	if err != nil {
		return nil, err
	}
	result, err := json.Marshal(d)
	if err != nil {
		return nil, err
	}
	sealed := key.Seal(nil, nil, result, label)
	delivery, err := m.sealDelivery(label, job.Input, d)
	if err != nil {
		return nil, err
	}
	envelope, err := json.Marshal(map[string][]byte{"sealed": sealed, "delivery": delivery})
	if err != nil {
		return nil, err
	}
	if err = m.store.writeLiveReceipt(ctx, item.inst, item.id, lease.Fence, envelope); err != nil {
		return nil, err
	}
	return sealed, nil
}

// Polling also recovers committed work after a process restart or an abandoned foreground request.
func (m *messageService) run(ctx context.Context) {
	ticker := time.NewTicker(15 * time.Second)
	defer ticker.Stop()
	for {
		item, err := m.store.nextMessage(ctx)
		if err == nil {
			attempt, cancel := context.WithTimeout(ctx, 50*time.Second)
			_, err = m.classifyQueued(attempt, item)
			cancel()
			if err == nil {
				continue
			}
		}
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
		}
	}
}
