package main

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"net/http/httptest"
	"testing"
	"time"
)

// No device or provider connection is present while the restarted worker finishes the payment.
func TestPostgresMessageOutboxOfflineRecovery(t *testing.T) {
	ctx, owner, db, dsn := openTestStore(t)
	secret := "synthetic-device-secret"
	digest := sha256.Sum256([]byte(secret))
	inst := installation{testUUID(t), testUUID(t), digest[:]}
	id := testUUID(t)
	if err := db.Register(ctx, inst); err != nil {
		t.Fatal(err)
	}
	defer owner.Exec(context.Background(), "DELETE FROM financepro.rehearsal_installations WHERE id=$1", inst.ID)
	in := noticeFixture(t)
	in.Events = in.Events[:1]
	root := base64.StdEncoding.EncodeToString(bytes.Repeat([]byte{7}, 32))
	queue, err := newQueueCipher(root)
	if err != nil {
		t.Fatal(err)
	}
	service := &messageService{queue: queue, store: db, interpret: func(context.Context, messageInput) (messageDecision, error) { return messageDecision{}, errProvider }}
	request := func(app *messageService) ([]byte, error) {
		data, _ := json.Marshal(in)
		r := httptest.NewRequest("PUT", "/live/messages/"+id, bytes.NewReader(data))
		r.SetPathValue("batch", id)
		r.Header.Set("Content-Type", "application/json")
		r.Header.Set("X-Installation-Secret", secret)
		w := httptest.NewRecorder()
		a := api{messages: app}
		err := a.messageBatch(w, r, inst)
		return w.Body.Bytes(), err
	}
	if _, err = request(service); !errors.Is(err, errProvider) {
		t.Fatalf("first request: %v", err)
	}
	var encrypted []byte
	if err = owner.QueryRow(ctx, "SELECT pending_message FROM financepro.live_batches WHERE installation_id=$1 AND id=$2", inst.ID, id).Scan(&encrypted); err != nil || len(encrypted) == 0 || bytes.Contains(encrypted, []byte(in.Events[0].Message)) {
		t.Fatal("pending input not encrypted")
	}
	oldText := in.Events[0].Message
	in.Events[0].Message += " changed"
	if _, err = request(service); !errors.Is(err, ErrConflict) {
		t.Fatalf("mutated batch: %v", err)
	}
	in.Events[0].Message = oldText
	if _, err = request(service); !errors.Is(err, errLiveBusy) {
		t.Fatalf("concurrent retry: %v", err)
	}
	// Move the lease deadline forward without waiting a real minute.
	if _, err = owner.Exec(ctx, "UPDATE financepro.live_batches SET lease_until=now() WHERE installation_id=$1 AND id=$2", inst.ID, id); err != nil {
		t.Fatal(err)
	}
	fresh, err := openPostgres(ctx, dsn)
	if err != nil {
		t.Fatal(err)
	}
	defer fresh.Close()
	reopened, err := newQueueCipher(root)
	if err != nil {
		t.Fatal(err)
	}
	ran := make(chan bool, 2)
	resumed := &messageService{queue: reopened, store: fresh, interpret: func(_ context.Context, input messageInput) (messageDecision, error) {
		ran <- len(input.Events) == 1 && input.Events[0].Message == oldText
		return messageDecision{Groups: []messageGroup{{Events: []int{1}, Kind: "expense", liveMoney: liveMoney{18550, "TRY"}, Merchant: "TRENDYOL YEMEK", Category: "category_dining", AmountQuote: "185,50"}}}, nil
	}}
	workerCtx, stop := context.WithCancel(ctx)
	done := make(chan struct{})
	go func() { defer close(done); resumed.run(workerCtx) }()
	defer func() { stop(); <-done }()
	select {
	case matches := <-ran:
		if !matches {
			t.Fatal("input changed after restart")
		}
	case <-time.After(3 * time.Second):
		t.Fatal("no autonomous retry")
	}
	for {
		var complete bool
		err = owner.QueryRow(ctx, "SELECT decision IS NOT NULL AND pending_message IS NULL FROM financepro.live_batches WHERE installation_id=$1 AND id=$2", inst.ID, id).Scan(&complete)
		if err != nil {
			t.Fatal(err)
		}
		if complete {
			break
		}
		select {
		case <-ctx.Done():
			t.Fatal("receipt not committed")
		case <-time.After(10 * time.Millisecond):
		}
	}
	first, err := request(resumed)
	if err != nil || !bytes.Contains(first, []byte("category_dining")) {
		t.Fatalf("collect result: %v", err)
	}
	again, err := request(resumed)
	if err != nil || !bytes.Equal(first, again) || len(ran) != 0 {
		t.Fatal("result replay triggered a second booking or model call")
	}
}
