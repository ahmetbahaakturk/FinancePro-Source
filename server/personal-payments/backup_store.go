package main

import (
	"context"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"slices"
	"time"

	"github.com/jackc/pgx/v5"
)

type postgresBackups struct {
	*postgresStore
	crypto *backupCipher
}

func openBackups(ctx context.Context, s *postgresStore, encoded string) (*postgresBackups, error) {
	c, err := newBackupCipher(encoded)
	if err != nil {
		return nil, err
	}
	b := &postgresBackups{s, c}
	// Abort startup on a changed key. A misconfigured deployment must never replace readable archives.
	err = pgx.BeginFunc(ctx, s.pool, func(tx pgx.Tx) error {
		var schemaOK bool
		if err := tx.QueryRow(ctx, `SELECT has_table_privilege('financepro.backup_heads','SELECT') AND has_table_privilege('financepro.backup_heads','UPDATE') AND has_table_privilege('financepro.backup_blobs','DELETE') AND has_table_privilege('financepro.backup_recoveries','INSERT') AND has_column_privilege('financepro.rehearsal_installations','secret_digest','UPDATE')`).Scan(&schemaOK); err != nil || !schemaOK {
			return errors.New("backup schema and grants are required")
		}
		const marker = "financepro backup key verified"
		if _, err := tx.Exec(ctx, "INSERT INTO financepro.backup_keycheck(singleton,sealed) VALUES(true,$1) ON CONFLICT DO NOTHING", c.seal("keycheck", []byte(marker))); err != nil {
			return err
		}
		var data []byte
		if err := tx.QueryRow(ctx, "SELECT sealed FROM financepro.backup_keycheck WHERE singleton").Scan(&data); err != nil {
			return err
		}
		val, err := c.open("keycheck", data)
		if err != nil || string(val) != marker {
			return errors.New("backup key verification failed")
		}
		return nil
	})
	return b, err
}

// Serializes a snapshot commit, installer credential rotation and staged writes for the same owner.
func lockBackup(ctx context.Context, tx pgx.Tx, owner string) error {
	_, err := tx.Exec(ctx, "SELECT pg_advisory_xact_lock(hashtextextended($1, 1161909))", owner)
	return err
}

func (b *postgresBackups) head(ctx context.Context, owner string) (backupHead, error) {
	return b.readHead(ctx, b.pool, owner)
}
func (b *postgresBackups) readHead(ctx context.Context, db rowReader, owner string) (backupHead, error) {
	var h backupHead
	var saved time.Time
	var sealed []byte
	err := db.QueryRow(ctx, "SELECT revision, saved_at, manifest FROM financepro.backup_heads WHERE owner_id=$1", owner).Scan(&h.Revision, &saved, &sealed)
	if errors.Is(err, pgx.ErrNoRows) {
		return h, nil
	}
	if err != nil {
		return h, err
	}
	h.SavedAt = saved.UnixMilli()
	data, err := b.crypto.open(fmt.Sprintf("%s/head/%d", owner, h.Revision), sealed)
	if err != nil {
		return h, err
	}
	if json.Unmarshal(data, &h.backupManifest) != nil || !h.backupManifest.valid() {
		return h, errors.New("invalid stored backup")
	}
	return h, nil
}
func (b *postgresBackups) chunk(ctx context.Context, i installation, digest string, headOnly bool) ([]byte, int, error) {
	address := b.crypto.address(i.OwnerID, digest)
	var size int
	var sealed []byte
	var err error
	if headOnly {
		// Extend a deduplicated staged upload's lease without downloading its encrypted contents.
		err = b.pool.QueryRow(ctx, `UPDATE financepro.backup_blobs SET touched_at=now() WHERE owner_id=$1 AND address=$2 RETURNING bytes`, i.OwnerID, address).Scan(&size)
	} else {
		err = b.pool.QueryRow(ctx, `SELECT bytes,sealed FROM financepro.backup_blobs WHERE owner_id=$1 AND address=$2`, i.OwnerID, address).Scan(&size, &sealed)
	}
	if errors.Is(err, pgx.ErrNoRows) {
		return nil, 0, ErrNotFound
	}
	if err != nil || headOnly {
		return nil, size, err
	}
	raw, err := b.crypto.open(i.OwnerID+"/chunk/"+digest, sealed)
	if err != nil {
		return nil, 0, err
	}
	if size != len(raw) {
		return nil, 0, errors.New("invalid chunk size")
	}
	return raw, size, nil
}
func (b *postgresBackups) putChunk(ctx context.Context, i installation, digest string, raw []byte) error {
	addr := b.crypto.address(i.OwnerID, digest)
	return pgx.BeginFunc(ctx, b.pool, func(tx pgx.Tx) error {
		if err := lockBackup(ctx, tx, i.OwnerID); err != nil {
			return err
		}
		if err := verifyInstallation(ctx, tx, i, false); err != nil {
			return err
		}
		res, err := tx.Exec(ctx, `UPDATE financepro.backup_blobs SET touched_at=now() WHERE owner_id=$1 AND address=$2`, i.OwnerID, addr)
		if err != nil || res.RowsAffected() > 0 {
			return err
		}
		_, err = tx.Exec(ctx, `DELETE FROM financepro.backup_blobs WHERE owner_id=$1 AND NOT retained AND touched_at < now()-interval '24 hours'`, i.OwnerID)
		if err != nil {
			return err
		}
		var total int64
		var count int
		if err = tx.QueryRow(ctx, "SELECT COALESCE(sum(bytes),0), count(*) FROM financepro.backup_blobs WHERE owner_id=$1", i.OwnerID).Scan(&total, &count); err != nil {
			return err
		}
		if total+int64(len(raw)) > 2<<30 || count >= 16384 {
			return errBackupQuota
		}
		sealed := b.crypto.seal(i.OwnerID+"/chunk/"+digest, raw)
		_, err = tx.Exec(ctx, `INSERT INTO financepro.backup_blobs(owner_id,address,bytes,sealed) VALUES($1,$2,$3,$4)`, i.OwnerID, addr, len(raw), sealed)
		return err
	})
}
func (b *postgresBackups) commit(ctx context.Context, i installation, in backupWrite) (h backupHead, err error) {
	err = pgx.BeginFunc(ctx, b.pool, func(tx pgx.Tx) error {
		if err := lockBackup(ctx, tx, i.OwnerID); err != nil {
			return err
		}
		if err := verifyInstallation(ctx, tx, i, false); err != nil {
			return err
		}
		current, err := b.readHead(ctx, tx, i.OwnerID)
		if err != nil {
			return err
		}
		if current.Revision > 0 && (*in.Base == current.Revision || *in.Base == current.Revision-1) && current.Bytes == in.Bytes && current.SHA256 == in.SHA256 && slices.Equal(current.Chunks, in.Chunks) {
			h = current
			return nil
		}
		if *in.Base != current.Revision {
			return ErrConflict
		}
		addresses, err := b.verifyArchive(ctx, tx, i.OwnerID, in.backupManifest)
		if err != nil {
			return err
		}
		// Mark newly retired chunks as leased: an in-flight restore can finish reading the old snapshot.
		if _, err = tx.Exec(ctx, `UPDATE financepro.backup_blobs SET retained=false,touched_at=now() WHERE owner_id=$1 AND retained AND NOT(address=ANY($2::bytea[]))`, i.OwnerID, addresses); err != nil {
			return err
		}
		if _, err = tx.Exec(ctx, `UPDATE financepro.backup_blobs SET retained=true WHERE owner_id=$1 AND NOT retained AND address=ANY($2::bytea[])`, i.OwnerID, addresses); err != nil {
			return err
		}
		h = backupHead{Revision: current.Revision + 1, SavedAt: time.Now().UnixMilli(), backupManifest: in.backupManifest}
		raw, err := json.Marshal(in.backupManifest)
		if err != nil {
			return err
		}
		sealed := b.crypto.seal(fmt.Sprintf("%s/head/%d", i.OwnerID, h.Revision), raw)
		_, err = tx.Exec(ctx, `INSERT INTO financepro.backup_heads(owner_id,revision,manifest,saved_at) VALUES($1,$2,$3,$4)
        ON CONFLICT(owner_id) DO UPDATE SET revision=excluded.revision,manifest=excluded.manifest,saved_at=excluded.saved_at`, i.OwnerID, h.Revision, sealed, time.UnixMilli(h.SavedAt))
		return err
	})
	return h, err
}

func (b *postgresBackups) verifyArchive(ctx context.Context, tx pgx.Tx, owner string, m backupManifest) ([][]byte, error) {
	sum := sha256.New()
	addresses := make([][]byte, 0, len(m.Chunks))
	var length int64
	for idx, d := range m.Chunks {
		address := b.crypto.address(owner, d)
		addresses = append(addresses, address)
		var sealed []byte
		err := tx.QueryRow(ctx, `SELECT sealed FROM financepro.backup_blobs WHERE owner_id=$1 AND address=$2`, owner, address).Scan(&sealed)
		if errors.Is(err, pgx.ErrNoRows) {
			return nil, ErrConflict
		}
		if err != nil {
			return nil, err
		}
		raw, err := b.crypto.open(owner+"/chunk/"+d, sealed)
		if err != nil {
			return nil, err
		}
		if idx < len(m.Chunks)-1 && len(raw) != backupChunkSize {
			return nil, errBadRequest
		}
		length += int64(len(raw))
		sum.Write(raw)
	}
	if length != m.Bytes || hex.EncodeToString(sum.Sum(nil)) != m.SHA256 {
		return nil, errBadRequest
	}
	return addresses, nil
}

// Return the canonical installation ID: preserving it keeps prior payment decisions and receipts reachable.
func (b *postgresBackups) recover(ctx context.Context, i installation, revision int64, fresh bool) (canonical string, err error) {
	err = pgx.BeginFunc(ctx, b.pool, func(tx pgx.Tx) error {
		if err := lockBackup(ctx, tx, i.OwnerID); err != nil {
			return err
		}
		var previous []byte
		err := tx.QueryRow(ctx, "SELECT id,secret_digest FROM financepro.rehearsal_installations WHERE owner_id=$1 FOR UPDATE", i.OwnerID).Scan(&canonical, &previous)
		if err != nil && !errors.Is(err, pgx.ErrNoRows) {
			return err
		}
		if err == nil && subtle.ConstantTimeCompare(previous, i.SecretDigest) == 1 {
			return nil
		}
		if !fresh {
			return ErrForbidden
		}
		h, err := b.readHead(ctx, tx, i.OwnerID)
		if err != nil {
			return err
		}
		if h.Revision != revision {
			return ErrConflict
		}
		if canonical == "" {
			canonical = i.ID
			_, err = tx.Exec(ctx, `INSERT INTO financepro.rehearsal_installations(id,owner_id,secret_digest) VALUES($1,$2,$3)`, i.ID, i.OwnerID, i.SecretDigest)
			if isDuplicate(err) {
				return ErrConflict
			}
			return err
		}
		if canonical == i.ID {
			return ErrForbidden
		}
		// A consumed recovery request cannot later rotate the binding back after another reinstall.
		result, err := tx.Exec(ctx, `INSERT INTO financepro.backup_recoveries(owner_id,request_id) VALUES($1,$2) ON CONFLICT DO NOTHING`, i.OwnerID, i.ID)
		if err != nil {
			return err
		}
		if result.RowsAffected() != 1 {
			return ErrForbidden
		}
		_, err = tx.Exec(ctx, `UPDATE financepro.rehearsal_installations SET secret_digest=$1 WHERE id=$2 AND owner_id=$3`, i.SecretDigest, canonical, i.OwnerID)
		return err
	})
	return canonical, err
}
