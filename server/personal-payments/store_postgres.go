package main

import (
	"context"
	"crypto/subtle"
	_ "embed"
	"errors"
	"fmt"
	"time"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgconn"
	"github.com/jackc/pgx/v5/pgxpool"
)

//go:embed migrations/001_rehearsal.sql
var rehearsalMigration string

//go:embed migrations/002_live.sql
var liveMigration string

//go:embed migrations/003_backup.sql
var backupMigration string

//go:embed migrations/004_message_outbox.sql
var messageOutboxMigration string

//go:embed migrations/005_message_delivery.sql
var messageDeliveryMigration string

//go:embed migrations/006_provider_connection.sql
var providerMigration string

type postgresStore struct{ pool *pgxpool.Pool }

var _ paymentStore = (*postgresStore)(nil)

func openPostgres(ctx context.Context, databaseURL string) (*postgresStore, error) {
	config, err := pgxpool.ParseConfig(databaseURL)
	if err != nil {
		return nil, errors.New("invalid PostgreSQL configuration")
	}
	config.MaxConns = 4
	config.ConnConfig.ConnectTimeout = 5 * time.Second
	pool, err := pgxpool.NewWithConfig(ctx, config)
	if err != nil {
		return nil, err
	}
	var version int
	err = pool.QueryRow(ctx, "SELECT COALESCE(max(version), 0) FROM financepro.rehearsal_schema_version").Scan(&version)
	if err != nil || version != 1 {
		pool.Close()
		return nil, errors.New("payment schema version 1 is required")
	}
	return &postgresStore{pool: pool}, nil
}

func (s *postgresStore) Close()                         { s.pool.Close() }
func (s *postgresStore) Ping(ctx context.Context) error { return s.pool.Ping(ctx) }

// The operator supplies the schema owner's connection for migrations. The runtime needs no DDL privileges.
func migratePostgres(ctx context.Context, databaseURL string) error {
	conn, err := pgx.Connect(ctx, databaseURL)
	if err != nil {
		return err
	}
	defer conn.Close(ctx)
	return pgx.BeginFunc(ctx, conn, func(tx pgx.Tx) error {
		if _, err := tx.Exec(ctx, "SELECT pg_advisory_xact_lock(17700301, 1)"); err != nil {
			return err
		}
		_, err := tx.Exec(ctx, "CREATE TABLE IF NOT EXISTS financepro.rehearsal_schema_version (version integer PRIMARY KEY)")
		if err != nil {
			return err
		}
		var version int
		if err = tx.QueryRow(ctx, "SELECT COALESCE(max(version), 0) FROM financepro.rehearsal_schema_version").Scan(&version); err != nil {
			return err
		}
		switch version {
		case 1:
			_, err = tx.Exec(ctx, liveMigration)
		case 0:
			if _, err := tx.Exec(ctx, rehearsalMigration); err != nil {
				return err
			}
			_, err = tx.Exec(ctx, "INSERT INTO financepro.rehearsal_schema_version (version) VALUES (1)")
			if err == nil {
				_, err = tx.Exec(ctx, liveMigration)
			}
		default:
			return fmt.Errorf("unsupported payment schema version %d", version)
		}
		if err == nil {
			_, err = tx.Exec(ctx, backupMigration)
		}
		if err == nil {
			_, err = tx.Exec(ctx, messageOutboxMigration)
		}
		if err == nil {
			_, err = tx.Exec(ctx, messageDeliveryMigration)
		}
		if err == nil {
			_, err = tx.Exec(ctx, providerMigration)
		}
		return err
	})
}

func (s *postgresStore) Register(ctx context.Context, in installation) error {
	_, err := s.pool.Exec(ctx, `INSERT INTO financepro.rehearsal_installations (id,owner_id,secret_digest)
        VALUES ($1,$2,$3) ON CONFLICT DO NOTHING`, in.ID, in.OwnerID, in.SecretDigest)
	if err != nil {
		return err
	}
	return s.Verify(ctx, in)
}

type rowReader interface {
	QueryRow(context.Context, string, ...any) pgx.Row
}

func (s *postgresStore) Verify(ctx context.Context, in installation) error {
	return verifyInstallation(ctx, s.pool, in, false)
}

func verifyInstallation(ctx context.Context, db rowReader, in installation, lock bool) error {
	sql := `SELECT secret_digest FROM financepro.rehearsal_installations WHERE id=$1 AND owner_id=$2`
	// Locking the installation serializes acceptance, replay, and acknowledgements for its ledger.
	if lock {
		sql += " FOR UPDATE"
	}
	var digest []byte
	err := db.QueryRow(ctx, sql, in.ID, in.OwnerID).Scan(&digest)
	if errors.Is(err, pgx.ErrNoRows) {
		return ErrForbidden
	}
	if err != nil {
		return err
	}
	if len(digest) != 32 || subtle.ConstantTimeCompare(in.SecretDigest, digest) != 1 {
		return ErrForbidden
	}
	return nil
}

func isDuplicate(err error) bool {
	var pgErr *pgconn.PgError
	return errors.As(err, &pgErr) && pgErr.Code == "23505"
}
