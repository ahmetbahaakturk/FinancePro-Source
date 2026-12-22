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
)

func TestPostgresIndependentUploadsAndReplacementPhone(t *testing.T) {
	ctx, admin, db, _ := openTestStore(t)
	secret := "fixture-original"
	digest := sha256.Sum256([]byte(secret))
	inst := installation{testUUID(t), testUUID(t), digest[:]}
	if err := db.Register(ctx, inst); err != nil {
		t.Fatal(err)
	}
	defer admin.Exec(context.Background(), "DELETE FROM financepro.rehearsal_installations WHERE id=$1", inst.ID)
	queue, err := newQueueCipher(base64.StdEncoding.EncodeToString(bytes.Repeat([]byte{5}, 32)))
	if err != nil {
		t.Fatal(err)
	}
	calls := 0
	app := api{messages: &messageService{store: db, queue: queue, interpret: func(context.Context, messageInput) (messageDecision, error) {
		calls++
		if calls == 1 {
			return messageDecision{}, errProvider
		}
		return messageDecision{Groups: []messageGroup{{Events: []int{1}, Kind: "ignore"}}}, nil
	}}}
	input := noticeFixture(t)
	input.Events = input.Events[:1]
	put := func(id string) {
		t.Helper()
		b, _ := json.Marshal(input)
		req := httptest.NewRequest("PUT", "/", bytes.NewReader(b))
		req.Header.Set("Content-Type", "application/json")
		req.Header.Set("X-Installation-Secret", secret)
		req.SetPathValue("batch", id)
		w := httptest.NewRecorder()
		if err := app.enqueueMessage(w, req, inst); err != nil || w.Code != 202 {
			t.Fatalf("stage: %v, %d", err, w.Code)
		}
	}
	first, second := testUUID(t), testUUID(t)
	put(first)
	put(first)
	item, err := db.nextMessage(ctx)
	if err != nil {
		t.Fatal(err)
	}
	if _, err = app.messages.classifyQueued(ctx, item); !errors.Is(err, errProvider) {
		t.Fatal("expected outage")
	}
	input.Events[0].ID = testUUID(t)
	put(second)
	if calls != 1 {
		t.Fatal("upload waited for the provider")
	}
	page, err := db.deliveryPage(ctx, inst, 0)
	if err != nil || page.Pending != 2 {
		t.Fatalf("pending: %v %d", err, page.Pending)
	}
	item, err = db.nextMessage(ctx)
	if err != nil || item.id != second {
		t.Fatal("first job blocked second")
	}
	if _, err = app.messages.classifyQueued(ctx, item); err != nil {
		t.Fatal(err)
	}
	replacement := inst
	fresh := sha256.Sum256([]byte("fixture-replacement"))
	replacement.SecretDigest = fresh[:]
	if _, err = admin.Exec(ctx, "UPDATE financepro.rehearsal_installations SET secret_digest=$2 WHERE id=$1", inst.ID, fresh[:]); err != nil {
		t.Fatal(err)
	}
	if _, err = db.deliveryPage(ctx, inst, 0); !errors.Is(err, ErrForbidden) {
		t.Fatal("retired credential accepted")
	}
	get := func(after string) deliveryPage {
		t.Helper()
		req := httptest.NewRequest("GET", "/", nil)
		req.SetPathValue("after", after)
		w := httptest.NewRecorder()
		if err := app.messageResults(w, req, replacement); err != nil {
			t.Fatal(err)
		}
		if bytes.Contains(w.Body.Bytes(), []byte(input.Events[0].Message)) {
			t.Fatal("source text exposed by recovery")
		}
		var result deliveryPage
		if err := json.Unmarshal(w.Body.Bytes(), &result); err != nil {
			t.Fatal(err)
		}
		return result
	}
	result := get("0")
	if result.Batch != second || result.Position != 1 || result.Result == nil || result.Result.Events[0].ID != input.Events[0].ID || result.Pending != 1 {
		t.Fatal("replacement lost accepted work")
	}
	if retry := get("0"); retry.Batch != second || calls != 2 {
		t.Fatal("lost poll response reclassified payment")
	}
	if _, err = admin.Exec(ctx, "UPDATE financepro.live_batches SET lease_until=now() WHERE installation_id=$1 AND id=$2", inst.ID, first); err != nil {
		t.Fatal(err)
	}
	item, err = db.nextMessage(ctx)
	if err != nil {
		t.Fatal(err)
	}
	if _, err = app.messages.classifyQueued(ctx, item); err != nil {
		t.Fatal(err)
	}
	if last := get("1"); last.Batch != first || last.Position != 2 || last.Pending != 0 {
		t.Fatal("late result lost behind cursor")
	}
	if end := get("2"); end.Result != nil || end.Pending != 0 {
		t.Fatal("unexpected extra result")
	}
}
