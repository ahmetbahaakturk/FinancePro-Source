package main

import (
	"context"
	"encoding/base64"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"reflect"
	"strings"
	"testing"
)

// These hooks exercise the transport boundary. PostgreSQL tests cover durable transitions.
type apiTestStore struct {
	paymentStore
	submitted  batchInput
	registered installation
	received   receiptInput
	verifyErr  error
}

func (s *apiTestStore) Register(ctx context.Context, i installation) error {
	s.registered = i
	return nil
}
func (s *apiTestStore) Verify(ctx context.Context, i installation) error { return s.verifyErr }
func (s *apiTestStore) Submit(ctx context.Context, i installation, id string, b batchInput) (batchView, error) {
	s.submitted = b
	return batchView{ID: id, State: "queued"}, nil
}
func (s *apiTestStore) Get(ctx context.Context, i installation, id string) (batchView, error) {
	result, err := interpretFixture(s.submitted)
	return batchView{ID: id, State: "ready", Decision: &result}, err
}
func (s *apiTestStore) Receipt(ctx context.Context, i installation, id, did string, b receiptInput) (batchView, error) {
	s.received = b
	return batchView{ID: id, State: "acknowledged"}, nil
}

func testAPI(store paymentStore) http.Handler {
	return (&api{store: store, owner: func(ctx context.Context, token string) (string, error) {
		if token != "test-token" {
			return "", errUnauthorized
		}
		return testOwner, nil
	}, ready: func(context.Context) error { return nil }, wake: make(chan struct{}, 1)}).handler()
}

func request(h http.Handler, method, path, body string) *httptest.ResponseRecorder {
	r := httptest.NewRequest(method, path, strings.NewReader(body))
	r.Header.Set("Authorization", "Bearer test-token")
	r.Header.Set("X-Installation-ID", testInstall)
	r.Header.Set("X-Installation-Secret", base64.RawURLEncoding.EncodeToString(make([]byte, 32)))
	r.Header.Set("Content-Type", "application/json")
	w := httptest.NewRecorder()
	h.ServeHTTP(w, r)
	return w
}

func TestFixtureHTTPContract(t *testing.T) {
	store := &apiTestStore{}
	h := testAPI(store)
	if r := request(h, "PUT", "/installation", ""); r.Code != 204 || store.registered.OwnerID != testOwner || len(store.registered.SecretDigest) != 32 {
		t.Fatal(r.Code)
	}
	path := "/batches/" + testBatch
	if r := request(h, "PUT", path, `{"fixture":"coffee-pair-v1","context_version":0}`); r.Code != 202 || r.Header().Get("Retry-After") == "" {
		t.Fatal(r.Code)
	}
	r := request(h, "GET", path, "")
	var view batchView
	if r.Code != 200 || json.Unmarshal(r.Body.Bytes(), &view) != nil || view.ID != testBatch || view.State != "ready" || view.Decision == nil {
		t.Fatal(r.Code)
	}
	d := view.Decision
	if d.Action != "create" || d.AmountMinor != 15000 || d.Kind != "EXPENSE" || d.Currency != "TRY" || d.CategoryID != "category_coffee" || !validID(d.ID) ||
		!reflect.DeepEqual(d.EvidenceIDs, []string{"coffee-sms", "coffee-push"}) {
		t.Fatal("fixture decision differs from wire contract")
	}
	if r := request(h, "PUT", path+"/receipts/"+d.ID, `{"status":"applied","context_version":1}`); r.Code != 200 || store.received.Status != "applied" {
		t.Fatal(r.Code)
	}
	manual, err := interpretFixture(batchInput{fixtureName, 1, testRecord})
	if err != nil || manual.Action != "attach" || manual.TargetRecordID != testRecord || manual.ContextVersion != 1 {
		t.Fatal("lost manual target")
	}
}

func TestSubmitRejectsUnspecifiedFinancialDataAndInvalidInputs(t *testing.T) {
	path := "/batches/" + testBatch
	for _, body := range []string{
		`{"fixture":"coffee-pair-v1","context_version":0,"text":"fictional private contents"}`,
		`{"fixture":"other","context_version":0}`, `{"fixture":"coffee-pair-v1"}`,
		`{"fixture":"coffee-pair-v1","context_version":-1}`,
		`{"fixture":"coffee-pair-v1","context_version":0,"existing_record_id":"not-an-id"}`,
		`{"fixture":"coffee-pair-v1","context_version":0} {}`,
		strings.Repeat("x", 2048),
	} {
		s := &apiTestStore{}
		r := request(testAPI(s), "PUT", path, body)
		if r.Code != 400 || s.submitted.Fixture != "" || strings.Contains(r.Body.String(), "fictional") {
			t.Fatal("invalid body accepted or echoed")
		}
	}
	r := request(testAPI(&apiTestStore{}), "PUT", path+"?body=invalid", "")
	if r.Code != 400 {
		t.Fatal("unexpected query string accepted")
	}
	if r := request(testAPI(&apiTestStore{verifyErr: ErrForbidden}), "GET", path, ""); r.Code != 403 {
		t.Fatal(r.Code)
	}
	if r := request(testAPI(&apiTestStore{verifyErr: errors.New("private error")}), "GET", path, ""); r.Code != 503 || strings.Contains(r.Body.String(), "private error") {
		t.Fatal("database error leaked")
	}
}
