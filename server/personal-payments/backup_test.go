package main

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"net/http/httptest"
	"strings"
	"testing"
	"time"
)

func testBackupKey(b byte) string {
	return base64.StdEncoding.EncodeToString(bytes.Repeat([]byte{b}, 32))
}
func chunkSum(v []byte) string { sum := sha256.Sum256(v); return hex.EncodeToString(sum[:]) }
func TestBackupEnvelopeAndManifest(t *testing.T) {
	c, err := newBackupCipher(testBackupKey(3))
	if err != nil {
		t.Fatal(err)
	}
	msg := []byte("fictional private attachment")
	sealed := c.seal("ownerA/chunk/hash", msg)
	if bytes.Contains(sealed, msg) || bytes.Equal(sealed, c.seal("ownerA/chunk/hash", msg)) {
		t.Fatal("envelope not randomized")
	}
	if _, err = c.open("ownerB/chunk/hash", sealed); err == nil {
		t.Fatal("cross owner substitution accepted")
	}
	sealed[len(sealed)-1] ^= 1
	if _, err = c.open("ownerA/chunk/hash", sealed); err == nil {
		t.Fatal("damaged ciphertext accepted")
	}
	if _, err = newBackupCipher("bad"); err == nil {
		t.Fatal("accepted wrong key length")
	}
	if bytes.Equal(c.address("one", "hash"), c.address("two", "hash")) {
		t.Fatal("addresses correlated across owners")
	}
	m := backupManifest{Bytes: 1, SHA256: chunkSum(msg), Chunks: []string{chunkSum(msg)}}
	if !m.valid() {
		t.Fatal("valid manifest rejected")
	}
	for _, size := range []int64{-1, 0, backupChunkSize + 1, backupMaxBytes + 1} {
		m.Bytes = size
		if m.valid() {
			t.Fatal("incorrect size was accepted")
		}
	}
}
func fakeBackupToken(method string, when int64) string {
	claims, _ := json.Marshal(map[string]any{"amr": []any{map[string]any{"method": method, "timestamp": when}}})
	return "fixture." + base64.RawURLEncoding.EncodeToString(claims) + ".fixture"
}
func TestFreshGoogleBackupProof(t *testing.T) {
	now := time.Now()
	for _, test := range []struct {
		method  string
		age     time.Duration
		allowed bool
	}{
		{"oauth", 0, true}, {"token_refresh", 0, false}, {"password", 0, false}, {"oauth", 31 * time.Minute, false}, {"oauth", -2 * time.Minute, false},
	} {
		req := httptest.NewRequest("GET", "/backup/head", nil)
		req.Header.Set("Authorization", "Bearer "+fakeBackupToken(test.method, now.Add(-test.age).Unix()))
		if freshGoogleLogin(req, now) != test.allowed {
			t.Fatal("wrong freshness decision")
		}
	}
}

// Exercises a real migration, runtime SQL grants, fresh Google credential recovery and a lost response.
func TestPostgresOwnerBackupReinstall(t *testing.T) {
	ctx, ownerDB, s, _ := openTestStore(t)
	b, err := openBackups(ctx, s, testBackupKey(41))
	if err != nil {
		t.Fatal(err)
	}
	if _, err = openBackups(ctx, s, testBackupKey(42)); err == nil {
		t.Fatal("wrong persisted key accepted")
	}
	owner := testUUID(t)
	t.Cleanup(func() {
		for _, table := range []string{"backup_recoveries", "backup_heads", "backup_blobs", "rehearsal_installations"} {
			_, _ = ownerDB.Exec(ctx, "DELETE FROM financepro."+table+" WHERE owner_id=$1", owner)
		}
	})
	fresh := fakeBackupToken("oauth", time.Now().Unix())
	old := fakeBackupToken("oauth", time.Now().Add(-time.Hour).Unix())
	handler := (&api{store: s, backups: b, owner: func(_ context.Context, token string) (string, error) {
		if token != fresh && token != old {
			return "", errUnauthorized
		}
		return owner, nil
	}}).handler()
	type device struct{ id, secret string }
	deviceA := device{testUUID(t), base64.RawURLEncoding.EncodeToString(bytes.Repeat([]byte{1}, 32))}
	deviceB := device{testUUID(t), base64.RawURLEncoding.EncodeToString(bytes.Repeat([]byte{2}, 32))}
	call := func(method, path, token string, dev device, body []byte, want int) *httptest.ResponseRecorder {
		t.Helper()
		req := httptest.NewRequest(method, path, bytes.NewReader(body))
		if token != "" {
			req.Header.Set("Authorization", "Bearer "+token)
		}
		req.Header.Set("X-Installation-ID", dev.id)
		req.Header.Set("X-Installation-Secret", dev.secret)
		if strings.Contains(path, "blobs") {
			req.Header.Set("Content-Type", "application/octet-stream")
		} else {
			req.Header.Set("Content-Type", "application/json")
		}
		w := httptest.NewRecorder()
		handler.ServeHTTP(w, req)
		if w.Code != want {
			t.Fatalf("%s %s: HTTP %d want %d: %s", method, path, w.Code, want, w.Body.String())
		}
		return w
	}
	call("GET", "/backup/head", "", deviceA, nil, 401)
	call("PUT", "/installation", old, deviceA, nil, 204)
	h := call("GET", "/backup/head", old, deviceA, nil, 200)
	if h.Body.String() != "{\"revision\":0}\n" {
		t.Fatal("missing empty revision")
	}
	first := bytes.Repeat([]byte("x"), backupChunkSize)
	last := []byte("sample receipt photo bytes")
	raw := append(append([]byte{}, first...), last...)
	digests := []string{chunkSum(first), chunkSum(last)}
	zero := int64(0)
	change := backupWrite{Base: &zero, backupManifest: backupManifest{int64(len(raw)), chunkSum(raw), digests}}
	asJSON := func(v any) []byte {
		d, err := json.Marshal(v)
		if err != nil {
			t.Fatal(err)
		}
		return d
	}
	call("PUT", "/backup/head", old, deviceA, asJSON(change), 409)
	call("PUT", "/backup/blobs/"+digests[0], old, deviceA, last, 400)
	call("PUT", "/backup/blobs/"+digests[0], old, deviceA, first, 204)
	call("PUT", "/backup/blobs/"+digests[1], old, deviceA, last, 204)
	invalid := change
	invalid.SHA256 = digests[0]
	call("PUT", "/backup/head", old, deviceA, asJSON(invalid), 400)
	head := call("PUT", "/backup/head", old, deviceA, asJSON(change), 200)
	if again := call("PUT", "/backup/head", old, deviceA, asJSON(change), 200); !bytes.Equal(head.Body.Bytes(), again.Body.Bytes()) {
		t.Fatal("commit replay changed head")
	}
	var stored []byte
	if err = ownerDB.QueryRow(ctx, "SELECT sealed FROM financepro.backup_blobs WHERE owner_id=$1 AND address=$2", owner, b.crypto.address(owner, digests[1])).Scan(&stored); err != nil || bytes.Contains(stored, last) {
		t.Fatal("storage exposes plaintext or is absent")
	}
	call("GET", "/backup/head", old, deviceB, nil, 403)
	if got := call("GET", "/backup/head", fresh, deviceB, nil, 200); !bytes.Equal(got.Body.Bytes(), head.Body.Bytes()) {
		t.Fatal("restore read wrong manifest")
	}
	if got := call("GET", "/backup/blobs/"+digests[1], fresh, deviceB, nil, 200); !bytes.Equal(got.Body.Bytes(), last) {
		t.Fatal("restore read wrong attachment bytes")
	}
	if got := call("HEAD", "/backup/blobs/"+digests[1], fresh, deviceB, nil, 200); got.Body.Len() != 0 || got.Header().Get("Content-Length") == "" {
		t.Fatal("invalid existence response")
	}
	call("PUT", "/backup/recover", old, deviceB, []byte(`{"revision":1}`), 403)
	call("PUT", "/backup/recover", fresh, deviceB, []byte(`{"revision":0}`), 409)
	recovered := call("PUT", "/backup/recover", fresh, deviceB, []byte(`{"revision":1}`), 200)
	if !bytes.Contains(recovered.Body.Bytes(), []byte(deviceA.id)) {
		t.Fatal("binding identity lost")
	}
	call("PUT", "/backup/recover", old, deviceB, []byte(`{"revision":1}`), 200)
	call("PUT", "/backup/head", fresh, deviceA, asJSON(change), 403)
	installed := device{deviceA.id, deviceB.secret}
	call("PUT", "/installation", old, installed, nil, 204)
	call("GET", "/backup/head", old, installed, nil, 200)
	small := backupWrite{Base: &zero, backupManifest: backupManifest{int64(len(last)), digests[1], digests[1:]}}
	call("PUT", "/backup/head", old, installed, asJSON(small), 409)
	one := int64(1)
	small.Base = &one
	call("PUT", "/backup/head", old, installed, asJSON(small), 200)
	next := device{testUUID(t), base64.RawURLEncoding.EncodeToString(bytes.Repeat([]byte{3}, 32))}
	call("PUT", "/backup/recover", fresh, next, []byte(`{"revision":2}`), 200)
	call("PUT", "/backup/recover", fresh, deviceB, []byte(`{"revision":2}`), 403)
}
