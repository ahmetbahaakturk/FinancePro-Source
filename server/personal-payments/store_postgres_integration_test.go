package main

import (
	"context"
	"crypto/rand"
	"crypto/sha256"
	"errors"
	"fmt"
	"os"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/jackc/pgx/v5"
)

func testUUID(t *testing.T) string {
	t.Helper()
	var b [16]byte
	if _, err := rand.Read(b[:]); err != nil {
		t.Fatal(err)
	}
	b[6] = b[6]&0x0f | 0x40
	b[8] = b[8]&0x3f | 0x80
	return fmt.Sprintf("%x-%x-%x-%x-%x", b[0:4], b[4:6], b[6:8], b[8:10], b[10:16])
}

func requireTestDB(t *testing.T, dsn string) {
	t.Helper()
	config, err := pgx.ParseConfig(dsn)
	if err != nil || !strings.HasSuffix(config.Database, "_test") {
		t.Fatal("integration tests require a dedicated database ending in _test")
	}
}

// The owner applies migrations. Service operations can use a separate limited runtime role.
func openTestStore(t *testing.T) (context.Context, *pgx.Conn, *postgresStore, string) {
	t.Helper()
	ownerDSN := os.Getenv("FINANCEPRO_TEST_DATABASE_URL")
	if ownerDSN == "" {
		t.Skip("set FINANCEPRO_TEST_DATABASE_URL to a dedicated PostgreSQL 17 test database")
	}
	requireTestDB(t, ownerDSN)
	runtimeDSN := os.Getenv("FINANCEPRO_TEST_RUNTIME_DATABASE_URL")
	if runtimeDSN == "" {
		runtimeDSN = ownerDSN
	}
	requireTestDB(t, runtimeDSN)
	ctx, cancel := context.WithTimeout(context.Background(), 35*time.Second)
	t.Cleanup(cancel)
	owner, err := pgx.Connect(ctx, ownerDSN)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = owner.Close(ctx) })
	if _, err = owner.Exec(ctx, "CREATE SCHEMA IF NOT EXISTS financepro"); err != nil {
		t.Fatal(err)
	}
	for range 2 {
		if err = migratePostgres(ctx, ownerDSN); err != nil {
			t.Fatal(err)
		}
	}
	db, err := openPostgres(ctx, runtimeDSN)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(db.Close)
	return ctx, owner, db, runtimeDSN
}

func TestPostgresRehearsalDurability(t *testing.T) {
	ctx, owner, db, runtimeDSN := openTestStore(t)
	var err error

	key := sha256.Sum256([]byte("synthetic installation credential"))
	in := installation{OwnerID: testUUID(t), ID: testUUID(t), SecretDigest: key[:]}
	// Cleanup is restricted to this test's unique installation. Its own jobs and receipts cascade.
	defer func() {
		_, _ = owner.Exec(context.Background(), "DELETE FROM financepro.rehearsal_installations WHERE id=$1 AND owner_id=$2", in.ID, in.OwnerID)
	}()
	for range 2 {
		if err = db.Register(ctx, in); err != nil {
			t.Fatal(err)
		}
	}
	wrong := in
	wrong.ID = testUUID(t)
	if err = db.Register(ctx, wrong); !errors.Is(err, ErrForbidden) {
		t.Fatalf("second installation: %v", err)
	}
	wrong = in
	wrong.OwnerID = testUUID(t)
	if err = db.Register(ctx, wrong); !errors.Is(err, ErrForbidden) {
		t.Fatalf("installation bound to another account: %v", err)
	}
	wrong = in
	wrong.SecretDigest = make([]byte, 32)
	if err = db.Verify(ctx, wrong); !errors.Is(err, ErrForbidden) {
		t.Fatalf("wrong secret: %v", err)
	}

	req := batchInput{Fixture: "coffee-pair-v1", ContextVersion: 1}
	batchID := testUUID(t)
	if _, err = db.Submit(ctx, wrong, batchID, req); !errors.Is(err, ErrForbidden) {
		t.Fatalf("unauthorized submit: %v", err)
	}
	var group sync.WaitGroup
	errs := make(chan error, 8)
	for range 8 {
		group.Add(1)
		go func() {
			defer group.Done()
			view, e := db.Submit(ctx, in, batchID, req)
			if e == nil && view.State != "queued" {
				e = fmt.Errorf("unexpected submit state %s", view.State)
			}
			errs <- e
		}()
	}
	group.Wait()
	close(errs)
	for e := range errs {
		if e != nil {
			t.Fatal(e)
		}
	}
	changed := req
	changed.ContextVersion++
	if _, err = db.Submit(ctx, in, batchID, changed); !errors.Is(err, ErrConflict) {
		t.Fatalf("changed retry: %v", err)
	}
	secondID := testUUID(t)
	if _, err = db.Submit(ctx, in, secondID, req); !errors.Is(err, ErrConflict) {
		t.Fatalf("occupied slot: %v", err)
	}

	first, err := db.Claim(ctx, time.Minute)
	if err != nil || first.BatchID != batchID {
		t.Fatalf("first claim: %v", err)
	}
	if _, err = db.Claim(ctx, time.Minute); !errors.Is(err, ErrNotFound) {
		t.Fatalf("leased work: %v", err)
	}
	// Simulate a process dying while it owns a lease, without introducing wall-clock sleeps.
	_, err = owner.Exec(ctx, `UPDATE financepro.rehearsal_batches SET lease_until=clock_timestamp()-interval '1 second'
        WHERE installation_id=$1 AND id=$2`, in.ID, batchID)
	if err != nil {
		t.Fatal(err)
	}
	second, err := db.Claim(ctx, time.Minute)
	if err != nil || second.Fence <= first.Fence {
		t.Fatalf("reclaim: %v", err)
	}
	d := decision{ID: testUUID(t), ContextVersion: 1, Action: "create", AmountMinor: 15000, Currency: "TRY", EvidenceIDs: []string{"push", "sms"}}
	if err = db.Complete(ctx, first, d); !errors.Is(err, ErrConflict) {
		t.Fatalf("lost lease accepted: %v", err)
	}
	if err = db.Complete(ctx, second, d); err != nil {
		t.Fatal(err)
	}
	if _, err = db.Submit(ctx, in, secondID, req); !errors.Is(err, ErrConflict) {
		t.Fatalf("ready slot: %v", err)
	}
	if _, err = db.Get(ctx, wrong, batchID); !errors.Is(err, ErrForbidden) {
		t.Fatalf("unauthorized get: %v", err)
	}

	// The user added a manual payment while the worker ran. Re-evaluate the same events with its ID.
	manual := testUUID(t)
	stale := receiptInput{Status: "stale", ContextVersion: 2, ExistingRecordID: manual}
	view, err := db.Receipt(ctx, in, batchID, d.ID, stale)
	if err != nil || view.State != "queued" {
		t.Fatalf("stale receipt: %v", err)
	}
	again, err := db.Claim(ctx, time.Minute)
	if err != nil || again.Input.ExistingRecordID != manual || again.Input.ContextVersion != 2 {
		t.Fatalf("fresh context: %v", err)
	}
	fresh := d
	fresh.ID = testUUID(t)
	fresh.ContextVersion = 2
	fresh.Action = "attach"
	fresh.TargetRecordID = manual
	if err = db.Complete(ctx, again, fresh); err != nil {
		t.Fatal(err)
	}
	for range 2 {
		view, err = db.Receipt(ctx, in, batchID, d.ID, stale)
		if err != nil || view.State != "ready" || view.Decision == nil || view.Decision.ID != fresh.ID {
			t.Fatalf("stale receipt replay: %v", err)
		}
	}

	// A restart and a lost mobile acknowledgement must keep the same committed decision.
	db.Close()
	db, err = openPostgres(ctx, runtimeDSN)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(db.Close)
	ack := receiptInput{Status: "applied", ContextVersion: 3}
	for range 2 {
		view, err = db.Receipt(ctx, in, batchID, fresh.ID, ack)
		if err != nil || view.State != "acknowledged" || view.Decision == nil || view.Decision.ID != fresh.ID {
			t.Fatalf("applied receipt: %v", err)
		}
	}
	bad := ack
	bad.ContextVersion++
	if _, err = db.Receipt(ctx, in, batchID, fresh.ID, bad); !errors.Is(err, ErrConflict) {
		t.Fatalf("changed receipt: %v", err)
	}
	if view, err = db.Submit(ctx, in, batchID, req); err != nil || view.State != "acknowledged" {
		t.Fatalf("initial replay after stale: %v", err)
	}
	if _, err = db.Submit(ctx, in, secondID, changed); err != nil {
		t.Fatal(err)
	}
}
