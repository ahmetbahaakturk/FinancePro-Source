package main

import (
	"context"
	"crypto/sha256"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"net/http/httptest"
	"slices"
	"strings"
	"testing"
)

func sref(s string) *string { return &s }
func sampleLive(t *testing.T) (liveInput, liveGroup) {
	t.Helper()
	ref := strings.Repeat("a", 64)
	m := liveMoney{15000, "TRY"}
	e := liveEvent{testUUID(t), 1, "sms", 1_795_000_000_000, strings.Repeat("b", 64), liveSignals{[]string{"purchase", "debit", "completed"}, []liveMoney{m}, &ref}}
	return liveInput{[]liveEvent{e}, []livePrior{}}, liveGroup{[]string{e.ID}, "create", "expense", m, nil, "category_other"}
}
func checkedAction(t *testing.T, in liveInput, d liveDecision, idx int, want string) {
	t.Helper()
	got, err := in.checked(d)
	if err != nil || got.Groups[idx].Action != want {
		t.Fatalf("group %d: wanted %s", idx, want)
	}
}
func TestLiveDecisions(t *testing.T) {
	in, g := sampleLive(t)
	copyEvent := in.Events[0]
	copyEvent.ID = testUUID(t)
	copyEvent.Channel = "bank_push"
	in.Events = append(in.Events, copyEvent)
	g.EventIDs = append(g.EventIDs, copyEvent.ID)
	checkedAction(t, in, liveDecision{[]liveGroup{g}}, 0, "create")
	second := g
	second.EventIDs = second.EventIDs[1:]
	g.EventIDs = g.EventIDs[:1]
	checkedAction(t, in, liveDecision{[]liveGroup{g, second}}, 0, "pending")
	in.Events[1].Signals.Amounts = []liveMoney{{15100, "TRY"}}
	checkedAction(t, in, liveDecision{[]liveGroup{g, second}}, 0, "pending")
	in.Events[1].Signals.Amounts = in.Events[0].Signals.Amounts
	in.Events[1].Signals.Reference = sref(strings.Repeat("3", 64))
	checkedAction(t, in, liveDecision{[]liveGroup{g, second}}, 0, "create")
	in.Events = in.Events[:1]
	e := in.Events[0]
	prior := livePrior{testUUID(t), "expense", g.liveMoney, e.Received, e.Signals.Reference}
	in.Prior = []livePrior{prior}
	checkedAction(t, in, liveDecision{[]liveGroup{g}}, 0, "pending")
	in.Prior[0].Amount++
	checkedAction(t, in, liveDecision{[]liveGroup{g}}, 0, "pending")
	in.Prior[0] = prior
	g.Action = "attach"
	g.Category = ""
	g.Target = &prior.ID
	checkedAction(t, in, liveDecision{[]liveGroup{g}}, 0, "attach")
	in.Prior[0].Reference = nil
	checkedAction(t, in, liveDecision{[]liveGroup{g}}, 0, "pending")
	in.Prior = nil
	in.Events[0].Signals.Clues = []string{"completed", "transfer", "debit", "own"}
	g.Action = "neutral"
	g.Kind = "transfer"
	g.Target = nil
	checkedAction(t, in, liveDecision{[]liveGroup{g}}, 0, "neutral")
	g.Action = "create"
	g.Kind = "expense"
	g.Category = "category_other"
	checkedAction(t, in, liveDecision{[]liveGroup{g}}, 0, "pending")
	in.Events[0].Signals.Clues = []string{"credit", "salary", "completed"}
	g.Kind = "income"
	g.Category = "category_salary"
	checkedAction(t, in, liveDecision{[]liveGroup{g}}, 0, "create")
	g.Amount++
	checkedAction(t, in, liveDecision{[]liveGroup{g}}, 0, "pending")
	if _, err := in.checked(liveDecision{}); err == nil {
		t.Fatal("accepted missing event")
	}
}

type testLiveStore struct {
	saved  liveDecision
	calls  int
	digest []byte
}

func (s *testLiveStore) leaseLive(_ context.Context, _ installation, _ string, d []byte) (liveLease, error) {
	if s.saved.Groups != nil {
		if !slices.Equal(s.digest, d) {
			return liveLease{}, ErrConflict
		}
		return liveLease{Cached: &s.saved}, nil
	}
	s.calls++
	s.digest = slices.Clone(d)
	return liveLease{Fence: 1}, nil
}
func (s *testLiveStore) finishLive(_ context.Context, _ installation, _ string, _ int64, d liveDecision) error {
	s.saved = d
	return nil
}
func TestLiveHTTPReplayAndIneligiblePayload(t *testing.T) {
	in, g := sampleLive(t)
	s := &testLiveStore{}
	var calls int
	a := &api{owner: func(context.Context, string) (string, error) { return testOwner, nil }, store: &apiTestStore{},
		live: &liveService{store: s, interpret: func(_ context.Context, in liveInput) (liveDecision, error) {
			calls++
			return liveDecision{[]liveGroup{g}}, nil
		}}}
	path := "/live/batches/" + testBatch
	body, _ := json.Marshal(in)
	handler := a.handler()
	for _, malformed := range []string{`{"message":"private"}`, strings.Replace(string(body), `"clues":`, `"body":"private","clues":`, 1), strings.Replace(string(body), "purchase", "private text", 1)} {
		if r := request(handler, "PUT", path, malformed); r.Code != 400 {
			t.Fatalf("bad input: %d", r.Code)
		}
	}
	if calls != 0 {
		t.Fatal("invalid input incurred a model call")
	}
	old := g
	for range 2 {
		r := request(handler, "PUT", path, string(body))
		var out struct {
			Batch  string      `json:"batch_id"`
			Groups []liveGroup `json:"groups"`
		}
		if r.Code != 200 || json.Unmarshal(r.Body.Bytes(), &out) != nil || out.Batch != testBatch || len(out.Groups) != 1 || out.Groups[0].Amount != old.Amount || out.Groups[0].Action != "create" {
			t.Fatal("bad decision response")
		}
	}
	if calls != 1 || s.calls != 1 {
		t.Fatal("replay incurred a model call")
	}
	in.Events[0].Received++
	body, _ = json.Marshal(in)
	if r := request(handler, "PUT", path, string(body)); r.Code != 409 {
		t.Fatal("changed ID accepted")
	}
	a.store = &apiTestStore{verifyErr: ErrForbidden}
	if r := request(handler, "PUT", path, string(body)); r.Code != 403 {
		t.Fatal("installation check missing")
	}
	bare := httptest.NewRequest("PUT", path, nil)
	rr := httptest.NewRecorder()
	handler.ServeHTTP(rr, bare)
	if rr.Code != 401 {
		t.Fatal("unauthenticated request accepted")
	}
}

type liveTransport func(*http.Request) (*http.Response, error)

func (rt liveTransport) RoundTrip(r *http.Request) (*http.Response, error) { return rt(r) }
func TestLiveProviderWire(t *testing.T) {
	in, _ := sampleLive(t)
	var called bool
	client := &http.Client{Transport: liveTransport(func(req *http.Request) (*http.Response, error) {
		called = true
		body, err := io.ReadAll(req.Body)
		if err != nil {
			t.Fatal(err)
		}
		var payload struct {
			Input     string
			Model     string
			Store     *bool
			Reasoning struct{ Effort string }
		}
		if json.Unmarshal(body, &payload) != nil || payload.Model != "gpt-6.2-sol" || payload.Reasoning.Effort != "medium" ||
			payload.Store == nil || *payload.Store ||
			strings.Contains(payload.Input, in.Events[0].ID) || strings.Contains(payload.Input, in.Events[0].Source) || strings.Contains(payload.Input, *in.Events[0].Signals.Reference) {
			t.Fatal("unscoped provider request")
		}
		r := struct {
			Status string
			Output []map[string]any
		}{"completed", []map[string]any{{"type": "message", "content": []map[string]string{{"type": "output_text", "text": `{"groups":[{"event_ids":["e1"],"action":"create","kind":"expense","amount_minor":15000,"currency":"TRY","target":null,"category":"category_other"}]}`}}}}}
		b, _ := json.Marshal(r)
		return &http.Response{StatusCode: 200, Body: io.NopCloser(strings.NewReader(string(b)))}, nil
	})}
	d, err := interpretLive(context.Background(), client, "fixture-only", in, liveProfile)
	if err != nil || !called || len(d.Groups) != 1 || d.Groups[0].EventIDs[0] != in.Events[0].ID {
		t.Fatal("failed alias expansion")
	}
}
func TestPostgresLiveDurability(t *testing.T) {
	ctx, owner, db, _ := openTestStore(t)
	if err := db.checkLiveSchema(ctx); err != nil {
		t.Fatal(err)
	}
	key := sha256.Sum256([]byte("synthetic key"))
	inst := installation{testUUID(t), testUUID(t), key[:]}
	if err := db.Register(ctx, inst); err != nil {
		t.Fatal(err)
	}
	defer owner.Exec(context.Background(), "DELETE FROM financepro.rehearsal_installations WHERE id=$1", inst.ID)
	in, g := sampleLive(t)
	id := testUUID(t)
	d := sha256.Sum256([]byte(id))
	l, err := db.leaseLive(ctx, inst, id, d[:])
	if err != nil || l.Fence != 1 {
		t.Fatalf("first lease: %v", err)
	}
	if _, err = db.leaseLive(ctx, inst, id, d[:]); !errors.Is(err, errLiveBusy) {
		t.Fatal("concurrent request accepted")
	}
	if err = db.finishLive(ctx, inst, id, 99, liveDecision{[]liveGroup{g}}); !errors.Is(err, errLiveBusy) {
		t.Fatal("wrong fence accepted")
	}
	if err = db.finishLive(ctx, inst, id, l.Fence, liveDecision{[]liveGroup{g}}); err != nil {
		t.Fatal(err)
	}
	l, err = db.leaseLive(ctx, inst, id, d[:])
	if err != nil || l.Cached == nil || l.Cached.Groups[0].Amount != 0 {
		t.Fatal("receipt contains financial data or cannot be replayed")
	}
	if err = hydrateLive(l.Cached, in); err != nil || l.Cached.Groups[0].Amount != g.Amount {
		t.Fatal("failed to hydrate receipt")
	}
	d[0] ^= 2
	if _, err = db.leaseLive(ctx, inst, id, d[:]); !errors.Is(err, ErrConflict) {
		t.Fatal("wrong digest accepted")
	}
	id = testUUID(t)
	for range 3 {
		if _, err = db.leaseLive(ctx, inst, id, d[:]); err != nil {
			t.Fatal(err)
		}
		if _, err = owner.Exec(ctx, "UPDATE financepro.live_batches SET lease_until='-infinity' WHERE installation_id=$1 AND id=$2", inst.ID, id); err != nil {
			t.Fatal(err)
		}
	}
	if _, err = db.leaseLive(ctx, inst, id, d[:]); !errors.Is(err, errLiveQuota) {
		t.Fatal("batch quota was not enforced")
	}
	// One completed attempt plus three for this batch and 32*3 calls fill the daily quota.
	_, err = owner.Exec(ctx, `INSERT INTO financepro.live_batches
		(installation_id,id,events_digest,attempt_day,attempts_today)
		SELECT $1,gen_random_uuid(),$2,(now() AT TIME ZONE 'UTC')::date,3 FROM generate_series(1,32)`, inst.ID, d[:])
	if err != nil {
		t.Fatal(err)
	}
	if _, err = db.leaseLive(ctx, inst, testUUID(t), d[:]); !errors.Is(err, errLiveQuota) {
		t.Fatal("daily call quota was not enforced")
	}
	if _, err = owner.Exec(ctx, "UPDATE financepro.live_batches SET attempt_day=attempt_day-1 WHERE installation_id=$1", inst.ID); err != nil {
		t.Fatal(err)
	}
	if _, err = db.leaseLive(ctx, inst, id, d[:]); err != nil {
		t.Fatal("next UTC day did not reopen the quota")
	}
}
