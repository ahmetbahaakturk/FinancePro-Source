package main

import (
	"context"
	"encoding/base64"
	"encoding/json"
	"errors"
	"io"
	"net"
	"net/http"
	"net/url"
	"strings"
	"time"
)

var errUnauthorized = errors.New("unauthorized")
var errAuthUnavailable = errors.New("authentication unavailable")

type verifyOwner func(context.Context, string) (string, error)
type authService struct {
	userURL    string
	issuer     string
	ownerEmail string
	client     *http.Client
	now        func() time.Time
}

func newAuthService(userURL, issuer, ownerEmail string, allowLoopbackTest bool) (*authService, error) {
	local, domain, ok := strings.Cut(ownerEmail, "@")
	if !ok || local == "" || domain == "" || strings.Contains(domain, "@") || strings.ContainsAny(ownerEmail, " \r\n\t") {
		return nil, errors.New("a single owner email is required")
	}
	for _, raw := range []string{userURL, issuer} {
		u, err := url.Parse(raw)
		if err != nil || u.Hostname() == "" || u.User != nil || u.Fragment != "" || u.RawQuery != "" {
			return nil, errors.New("Auth URLs must use HTTPS")
		}
		if u.Scheme != "https" && !(allowLoopbackTest && u.Scheme == "http" && net.ParseIP(u.Hostname()).IsLoopback()) {
			return nil, errors.New("Auth requires HTTPS outside explicit local tests")
		}
	}
	return &authService{userURL: userURL, issuer: issuer, ownerEmail: ownerEmail, now: time.Now, client: &http.Client{
		Timeout:       5 * time.Second,
		CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse },
	}}, nil
}

type authProfile struct {
	ID          string `json:"id"`
	Email       string `json:"email"`
	Confirmed   string `json:"email_confirmed_at"`
	AppMetadata struct {
		Provider string `json:"provider"`
	} `json:"app_metadata"`
}

type ownerClaims struct {
	Subject   string          `json:"sub"`
	Issuer    string          `json:"iss"`
	Audience  json.RawMessage `json:"aud"`
	Role      string          `json:"role"`
	Owner     bool            `json:"financepro_owner"`
	Expires   int64           `json:"exp"`
	NotBefore int64           `json:"nbf"`
}

// GoTrue verifies the MAC on this exact bearer. Never trust the client payload before a
// successful /user response, and never follow redirects with an owner's credential.
func (s *authService) verify(ctx context.Context, token string) (string, error) {
	parts := strings.Split(token, ".")
	if len(token) > 8192 || len(parts) != 3 || parts[2] == "" {
		return "", errUnauthorized
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, s.userURL, nil)
	if err != nil {
		return "", errAuthUnavailable
	}
	req.Header.Set("Authorization", "Bearer "+token)
	req.Header.Set("User-Agent", "FinancePro-Personal/1.0")
	resp, err := s.client.Do(req)
	if err != nil {
		return "", errAuthUnavailable
	}
	defer resp.Body.Close()
	if resp.StatusCode == http.StatusUnauthorized || resp.StatusCode == http.StatusForbidden {
		return "", errUnauthorized
	}
	if resp.StatusCode != http.StatusOK {
		return "", errAuthUnavailable
	}
	var profile authProfile
	body, err := io.ReadAll(io.LimitReader(resp.Body, 32*1024+1))
	if err != nil || len(body) > 32*1024 || json.Unmarshal(body, &profile) != nil {
		return "", errAuthUnavailable
	}
	header, err := base64.RawURLEncoding.DecodeString(parts[0])
	var signing struct {
		Alg string `json:"alg"`
	}
	if err != nil || json.Unmarshal(header, &signing) != nil || signing.Alg != "HS256" {
		return "", errUnauthorized
	}
	payload, err := base64.RawURLEncoding.DecodeString(parts[1])
	var claims ownerClaims
	if err != nil || json.Unmarshal(payload, &claims) != nil {
		return "", errUnauthorized
	}
	now := s.now().Unix()
	if claims.Issuer != s.issuer || !hasAudience(claims.Audience) || claims.Expires <= now || claims.NotBefore > now {
		return "", errUnauthorized
	}
	if !claims.Owner || claims.Role != "authenticated" || !validID(claims.Subject) || claims.Subject != profile.ID ||
		profile.Email != s.ownerEmail || profile.Confirmed == "" || profile.AppMetadata.Provider != "google" {
		return "", ErrForbidden
	}
	return claims.Subject, nil
}

func hasAudience(raw json.RawMessage) bool {
	var single string
	if json.Unmarshal(raw, &single) == nil {
		return single == "authenticated"
	}
	var values []string
	if json.Unmarshal(raw, &values) != nil {
		return false
	}
	for _, v := range values {
		if v == "authenticated" {
			return true
		}
	}
	return false
}
