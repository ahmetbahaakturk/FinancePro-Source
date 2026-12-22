package main

import (
	"bytes"
	"context"
	"encoding/base64"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"
)

type messageFixtureStore struct{ digest, pending, sealed []byte }

func (s *messageFixtureStore) stageMessage(_ context.Context, _ installation, _ string, digest, pending []byte, _ int) ([]byte, error) {
	if s.digest != nil && !bytes.Equal(s.digest, digest) {
		return nil, ErrConflict
	}
	if s.digest == nil {
		s.digest = bytes.Clone(digest)
		s.pending = bytes.Clone(pending)
	}
	return nil, nil
}
func (s *messageFixtureStore) promoteMessage(context.Context, installation, string, []byte) error {
	return nil
}
func (s *messageFixtureStore) deliveryPage(context.Context, installation, int64) (deliveryPage, error) {
	return deliveryPage{}, nil
}
func (s *messageFixtureStore) nextMessage(context.Context) (pendingMessageID, error) {
	return pendingMessageID{}, ErrNotFound
}
func (s *messageFixtureStore) leaseLive(context.Context, installation, string, []byte) (liveLease, error) {
	return liveLease{Fence: 1, Sealed: s.sealed, Pending: s.pending}, nil
}
func (s *messageFixtureStore) writeLiveReceipt(_ context.Context, _ installation, _ string, _ int64, data []byte) error {
	var e struct {
		Sealed []byte `json:"sealed"`
	}
	if err := json.Unmarshal(data, &e); err != nil {
		return err
	}
	s.sealed = e.Sealed
	s.pending = nil
	return nil
}
func TestMessageRouteRetriesFailuresAndReplaysWithChangedMerchantContext(t *testing.T) {
	in := noticeFixture(t)
	in.Events = in.Events[:1]
	store := &messageFixtureStore{}
	queue, err := newQueueCipher(base64.StdEncoding.EncodeToString(make([]byte, 32)))
	if err != nil {
		t.Fatal(err)
	}
	calls := 0
	a := api{owner: func(context.Context, string) (string, error) { return testOwner, nil }, store: &apiTestStore{},
		messages: &messageService{queue: queue, store: store, interpret: func(context.Context, messageInput) (messageDecision, error) {
			calls++
			switch calls {
			case 1:
				return messageDecision{}, errProvider
			case 2:
				return messageDecision{}, nil // No decision for the input event.
			}
			return messageDecision{[]messageGroup{{Events: []int{1}, Kind: "expense", liveMoney: liveMoney{18550, "TRY"},
				Merchant: "TRENDYOL YEMEK", Category: "category_dining", AmountQuote: "185,50"}}}, nil
		}}}
	h := a.handler()
	path := "/live/messages/" + testBatch
	send := func() (int, []byte) {
		b, _ := json.Marshal(in)
		r := request(h, "PUT", path, string(b))
		return r.Code, r.Body.Bytes()
	}
	for _, stage := range []string{"provider unavailable", "incomplete decision"} {
		if status, _ := send(); status != http.StatusServiceUnavailable || len(store.sealed) != 0 || len(store.pending) == 0 || bytes.Contains(store.pending, []byte("TRENDYOL")) {
			t.Fatalf("%s should remain retryable without a receipt, status %d", stage, status)
		}
	}
	status, first := send()
	if status != 200 || len(store.pending) != 0 || len(store.sealed) == 0 || bytes.Contains(store.sealed, []byte("TRENDYOL")) {
		t.Fatal("receipt not protected")
	}
	in.Rules = []merchantAlias{}
	status, again := send()
	if status != 200 || !bytes.Equal(first, again) || calls != 3 {
		t.Fatal("lost response handling")
	}
	in.Events[0].Message += " new"
	if code, _ := send(); code != 409 {
		t.Fatal("changed event accepted")
	}
	rr := httptest.NewRecorder()
	h.ServeHTTP(rr, httptest.NewRequest("PUT", path, nil))
	if rr.Code != 401 {
		t.Fatal("owner verification missing")
	}
}
