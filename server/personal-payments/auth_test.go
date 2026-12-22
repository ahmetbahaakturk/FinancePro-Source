package main

import (
	"context"
	"encoding/base64"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"
)

const ownerEmail = "owner@example.invalid"
const testIssuer = "https://auth.example.invalid/v1"
const testOwner = "a1111111-1111-4111-8111-111111111111"
const testInstall = "b2222222-2222-4222-8222-222222222222"
const testBatch = "c3333333-3333-4333-8333-333333333333"
const testRecord = "d4444444-4444-4444-8444-444444444444"

func encodedJSON(value any) string {
	data, err := json.Marshal(value)
	if err != nil {
		panic(err)
	}
	return base64.RawURLEncoding.EncodeToString(data)
}

func TestAuthTrustsOnlyVerifiedPersonalOwner(t *testing.T) {
	const issuer = "https://financepro.example/auth"
	now := time.Unix(10000, 0)
	for _, test := range []struct {
		name   string
		status int
		edit   func(map[string]any, map[string]any)
		want   error
	}{
		{"owner", 200, nil, nil},
		{"another email", 200, func(c, p map[string]any) { p["email"] = "other@example.test" }, ErrForbidden},
		{"missing owner", 200, func(c, p map[string]any) { delete(c, "financepro_owner") }, ErrForbidden},
		{"role mismatch", 200, func(c, p map[string]any) { c["role"] = "service_role" }, ErrForbidden},
		{"different subject", 200, func(c, p map[string]any) { p["id"] = testRecord }, ErrForbidden},
		{"not confirmed", 200, func(c, p map[string]any) { delete(p, "email_confirmed_at") }, ErrForbidden},
		{"wrong provider", 200, func(c, p map[string]any) { p["app_metadata"] = map[string]string{"provider": "email"} }, ErrForbidden},
		{"expired", 200, func(c, p map[string]any) { c["exp"] = now.Unix() }, errUnauthorized},
		{"wrong issuer", 200, func(c, p map[string]any) { c["iss"] = "https://other.example/auth" }, errUnauthorized},
		{"wrong audience", 200, func(c, p map[string]any) { c["aud"] = []string{"wrong"} }, errUnauthorized},
		{"future", 200, func(c, p map[string]any) { c["nbf"] = now.Unix() + 1 }, errUnauthorized},
		{"upstream rejects token", 401, nil, errUnauthorized},
		{"upstream outage", 502, nil, errAuthUnavailable},
	} {
		t.Run(test.name, func(t *testing.T) {
			claims := map[string]any{"sub": testOwner, "iss": issuer, "aud": []string{"authenticated"}, "role": "authenticated", "financepro_owner": true, "exp": now.Unix() + 60}
			profile := map[string]any{"id": testOwner, "email": ownerEmail, "email_confirmed_at": "2026-01-01T00:00:00Z", "app_metadata": map[string]string{"provider": "google"}}
			if test.edit != nil {
				test.edit(claims, profile)
			}
			token := encodedJSON(map[string]string{"alg": "HS256"}) + "." + encodedJSON(claims) + ".test-signature"
			remote := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				if r.Header.Get("Authorization") != "Bearer "+token || r.Method != http.MethodGet || r.URL.Path != "/user" {
					t.Error("incorrect upstream request")
				}
				w.WriteHeader(test.status)
				_ = json.NewEncoder(w).Encode(profile)
			}))
			defer remote.Close()
			checker, err := newAuthService(remote.URL+"/user", issuer, ownerEmail, true)
			if err != nil {
				t.Fatal(err)
			}
			checker.now = func() time.Time { return now }
			got, err := checker.verify(context.Background(), token)
			if !errors.Is(err, test.want) || err == nil && got != testOwner {
				t.Fatalf("verify result %q, %v", got, err)
			}
		})
	}
}

func TestAuthRequiresExplicitOwnerAndEndpoints(t *testing.T) {
	for _, input := range []struct{ user, issuer, owner string }{
		{"", testIssuer, ownerEmail},
		{testIssuer + "/user", "", ownerEmail},
		{testIssuer + "/user", testIssuer, ""},
		{testIssuer + "/user", testIssuer, "owner"},
		{testIssuer + "/user", testIssuer, "other@example.invalid "},
	} {
		if _, err := newAuthService(input.user, input.issuer, input.owner, false); err == nil {
			t.Fatal("incomplete authentication configuration accepted")
		}
	}
}

func TestAuthRejectsInsecureOrRedirectedEndpoint(t *testing.T) {
	if _, err := newAuthService("http://127.0.0.1/user", testIssuer, ownerEmail, false); err == nil {
		t.Fatal("insecure production URL accepted")
	}
	if _, err := newAuthService("http://plain.example/user", testIssuer, ownerEmail, true); err == nil {
		t.Fatal("insecure remote test URL accepted")
	}
	target := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { t.Error("redirect unexpectedly followed") }))
	defer target.Close()
	remote := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		http.Redirect(w, r, target.URL, http.StatusTemporaryRedirect)
	}))
	defer remote.Close()
	checker, _ := newAuthService(remote.URL, testIssuer, ownerEmail, true)
	if _, err := checker.verify(context.Background(), "raw.payload.signature"); !errors.Is(err, errAuthUnavailable) {
		t.Fatal(err)
	}
}
