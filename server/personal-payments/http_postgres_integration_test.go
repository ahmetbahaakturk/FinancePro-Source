package main

import (
	"crypto/rand"
	"encoding/base64"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"reflect"
	"strings"
	"testing"
	"time"
)

// Exercise the Android wire protocol against a real queue, the worker and an isolated Auth double.
func TestPostgresFixtureHTTPRoundTrip(t *testing.T) {
	ctx, owner, store, _ := openTestStore(t)
	ownerID, installationID, batchID, manual := testUUID(t), testUUID(t), testUUID(t), testUUID(t)
	defer func() {
		_, _ = owner.Exec(ctx, "DELETE FROM financepro.rehearsal_installations WHERE id=$1 AND owner_id=$2", installationID, ownerID)
	}()
	issuer := "https://local-auth.example.test"
	token := encodedJSON(map[string]string{"alg": "HS256"}) + "." + encodedJSON(map[string]any{
		"sub": ownerID, "iss": issuer, "aud": "authenticated", "role": "authenticated", "financepro_owner": true, "exp": time.Now().Add(time.Minute).Unix(),
	}) + ".synthetic"
	provider := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Header.Get("Authorization") != "Bearer "+token {
			w.WriteHeader(http.StatusUnauthorized)
			return
		}
		_ = json.NewEncoder(w).Encode(map[string]any{"id": ownerID, "email": ownerEmail, "email_confirmed_at": "2026-01-01T00:00:00Z", "app_metadata": map[string]string{"provider": "google"}})
	}))
	defer provider.Close()
	auth, err := newAuthService(provider.URL+"/user", issuer, ownerEmail, true)
	if err != nil {
		t.Fatal(err)
	}
	a := api{store: store, owner: auth.verify, ready: store.Ping, wake: make(chan struct{}, 1)}
	endpoint := httptest.NewServer(a.handler())
	defer endpoint.Close()
	key := make([]byte, 32)
	if _, err = rand.Read(key); err != nil {
		t.Fatal(err)
	}
	secret := base64.RawURLEncoding.EncodeToString(key)
	send := func(method, path, body string, want int) batchView {
		t.Helper()
		req, err := http.NewRequestWithContext(ctx, method, endpoint.URL+path, strings.NewReader(body))
		if err != nil {
			t.Fatal(err)
		}
		req.Header.Set("Authorization", "Bearer "+token)
		req.Header.Set("X-Installation-ID", installationID)
		req.Header.Set("X-Installation-Secret", secret)
		req.Header.Set("Content-Type", "application/json")
		resp, err := endpoint.Client().Do(req)
		if err != nil {
			t.Fatal(err)
		}
		defer resp.Body.Close()
		if resp.StatusCode != want {
			t.Fatalf("%s %s: got %d, want %d", method, path, resp.StatusCode, want)
		}
		var view batchView
		if want == http.StatusOK || want == http.StatusAccepted {
			if err = json.NewDecoder(resp.Body).Decode(&view); err != nil {
				t.Fatal(err)
			}
		}
		return view
	}
	path := "/batches/" + batchID
	submit := `{"fixture":"coffee-pair-v1","context_version":0}`
	stale := `{"status":"stale","context_version":1,"existing_record_id":"` + manual + `"}`
	send("PUT", "/installation", "", 204)
	send("PUT", path, submit, 202)
	send("PUT", path, submit, 202)
	if err = processOne(ctx, store); err != nil {
		t.Fatal(err)
	}
	initial := send("GET", path, "", 200).Decision
	if initial == nil || initial.Action != "create" || initial.AmountMinor != 15000 ||
		!reflect.DeepEqual(initial.EvidenceIDs, []string{"coffee-sms", "coffee-push"}) {
		t.Fatal("expected one purchase backed by both sources")
	}
	receipt := path + "/receipts/"
	send("PUT", receipt+initial.ID, stale, 200)
	if err = processOne(ctx, store); err != nil {
		t.Fatal(err)
	}
	final := send("GET", path, "", 200).Decision
	if final == nil || final.ID == initial.ID || final.Action != "attach" || final.TargetRecordID != manual || final.ContextVersion != 1 {
		t.Fatal("manual purchase was not preserved")
	}
	for range 2 {
		v := send("PUT", receipt+final.ID, `{"status":"applied","context_version":2}`, 200)
		if v.State != "acknowledged" || v.Decision == nil || v.Decision.ID != final.ID {
			t.Fatal("unstable acknowledgement")
		}
	}
	if v := send("PUT", path, submit, 200); v.State != "acknowledged" {
		t.Fatal("lost acknowledgement resubmitted fixture")
	}
}
