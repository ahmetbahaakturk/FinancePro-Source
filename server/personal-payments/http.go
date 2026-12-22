package main

import (
	"context"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"io"
	"mime"
	"net/http"
	"strconv"
	"strings"
	"time"
)

var errBadRequest = errors.New("invalid request")

type api struct {
	store          paymentStore
	owner          verifyOwner
	ready          func(context.Context) error
	wake           chan struct{}
	evaluationPath string
	live           *liveService
	messages       *messageService
	backups        backupStore
	providers      *providerSettings
}

func (a *api) handler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, r *http.Request) { w.WriteHeader(http.StatusOK) })
	mux.HandleFunc("GET /readyz", func(w http.ResponseWriter, r *http.Request) {
		ctx, cancel := context.WithTimeout(r.Context(), 2*time.Second)
		defer cancel()
		if a.ready(ctx) != nil {
			respondError(w, errAuthUnavailable)
			return
		}
		w.WriteHeader(http.StatusOK)
	})
	mux.HandleFunc("PUT /installation", a.secure(a.register, false))
	a.backupRoutes(mux)
	mux.HandleFunc("GET /model-connection", a.secure(a.providerOptions, true))
	mux.HandleFunc("PUT /model-connection", a.secure(a.connectProvider, true))
	mux.HandleFunc("GET /model-evaluation", a.secure(a.evaluation, true))
	mux.HandleFunc("PUT /live/messages/{batch}", a.secure(a.messageBatch, true))
	mux.HandleFunc("PUT /live/inbox/{batch}", a.secure(a.enqueueMessage, true))
	mux.HandleFunc("GET /live/results/{after}", a.secure(a.messageResults, true))
	mux.HandleFunc("PUT /live/batches/{batch}", a.secure(a.liveBatch, true))
	mux.HandleFunc("PUT /batches/{batch}", a.secure(a.submit, true))
	mux.HandleFunc("GET /batches/{batch}", a.secure(a.get, true))
	mux.HandleFunc("PUT /batches/{batch}/receipts/{decision}", a.secure(a.receipt, true))
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Cache-Control", "no-store")
		w.Header().Set("X-Content-Type-Options", "nosniff")
		mux.ServeHTTP(w, r)
	})
}

type operation func(http.ResponseWriter, *http.Request, installation) error

func (a *api) secure(next operation, registered bool) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		if r.URL.RawQuery != "" {
			respondError(w, errBadRequest)
			return
		}
		cred, err := a.credentials(r)
		if err == nil && registered {
			err = a.store.Verify(r.Context(), cred)
		}
		if err == nil {
			err = next(w, r, cred)
		}
		if err != nil {
			respondError(w, err)
		}
	}
}

func (a *api) credentials(r *http.Request) (installation, error) {
	var zero installation
	bearer := r.Header.Values("Authorization")
	if len(bearer) != 1 {
		return zero, errUnauthorized
	}
	scheme, token, ok := strings.Cut(bearer[0], " ")
	if !ok || !strings.EqualFold(scheme, "Bearer") || token == "" || strings.ContainsAny(token, " \t\r\n") {
		return zero, errUnauthorized
	}
	ids, secrets := r.Header.Values("X-Installation-ID"), r.Header.Values("X-Installation-Secret")
	if len(ids) != 1 || !validID(ids[0]) || len(secrets) != 1 || len(secrets[0]) != 43 {
		return zero, errBadRequest
	}
	key, err := base64.RawURLEncoding.Strict().DecodeString(secrets[0])
	if err != nil || len(key) != 32 {
		return zero, errBadRequest
	}
	owner, err := a.owner(r.Context(), token)
	if err != nil {
		return zero, err
	}
	digest := sha256.Sum256(key)
	return installation{OwnerID: owner, ID: ids[0], SecretDigest: digest[:]}, nil
}

func (a *api) register(w http.ResponseWriter, r *http.Request, i installation) error {
	if r.Body != nil {
		b, err := io.ReadAll(io.LimitReader(r.Body, 1))
		if err != nil || len(b) != 0 {
			return errBadRequest
		}
	}
	if err := a.store.Register(r.Context(), i); err != nil {
		return err
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}

func (a *api) submit(w http.ResponseWriter, r *http.Request, i installation) error {
	id := r.PathValue("batch")
	var in struct {
		Fixture          string `json:"fixture"`
		ContextVersion   *int64 `json:"context_version"`
		ExistingRecordID string `json:"existing_record_id,omitempty"`
	}
	if !validID(id) || decode(w, r, &in) != nil || in.ContextVersion == nil ||
		in.Fixture != fixtureName || !validContext(*in.ContextVersion, in.ExistingRecordID) {
		return errBadRequest
	}
	result, err := a.store.Submit(r.Context(), i, id, batchInput{in.Fixture, *in.ContextVersion, in.ExistingRecordID})
	if err != nil {
		return err
	}
	status := http.StatusOK
	if result.State == "queued" || result.State == "running" {
		status = http.StatusAccepted
		a.notify()
	}
	return writeView(w, status, result)
}

func (a *api) get(w http.ResponseWriter, r *http.Request, i installation) error {
	id := r.PathValue("batch")
	if !validID(id) {
		return errBadRequest
	}
	view, err := a.store.Get(r.Context(), i, id)
	if err != nil {
		return err
	}
	return writeView(w, http.StatusOK, view)
}

func (a *api) receipt(w http.ResponseWriter, r *http.Request, i installation) error {
	id, did := r.PathValue("batch"), r.PathValue("decision")
	var in struct {
		Status           string `json:"status"`
		ContextVersion   *int64 `json:"context_version"`
		ExistingRecordID string `json:"existing_record_id,omitempty"`
	}
	if !validID(id) || !validID(did) || decode(w, r, &in) != nil || in.ContextVersion == nil || !validContext(*in.ContextVersion, in.ExistingRecordID) {
		return errBadRequest
	}
	if in.Status != "stale" && in.Status != "applied" || in.Status == "applied" && in.ExistingRecordID != "" {
		return errBadRequest
	}
	result, err := a.store.Receipt(r.Context(), i, id, did, receiptInput{in.Status, *in.ContextVersion, in.ExistingRecordID})
	if err != nil {
		return err
	}
	if result.State == "queued" {
		a.notify()
	}
	return writeView(w, http.StatusOK, result)
}

func validContext(revision int64, recordID string) bool {
	return revision >= 0 && (recordID == "" || validID(recordID))
}

func (a *api) notify() {
	select {
	case a.wake <- struct{}{}:
	default:
	}
}

func decode(w http.ResponseWriter, r *http.Request, value any) error {
	mt, _, err := mime.ParseMediaType(r.Header.Get("Content-Type"))
	if err != nil || mt != "application/json" {
		return errBadRequest
	}
	d := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1024))
	d.DisallowUnknownFields()
	if d.Decode(value) != nil || d.Decode(new(any)) != io.EOF {
		return errBadRequest
	}
	return nil
}

func writeView(w http.ResponseWriter, status int, v batchView) error {
	if v.State == "running" || v.State == "queued" {
		w.Header().Set("Retry-After", "1")
	}
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	// An interrupted delivery can be retried from durable storage.
	_ = json.NewEncoder(w).Encode(v)
	return nil
}

func respondError(w http.ResponseWriter, err error) {
	status, code := http.StatusServiceUnavailable, "temporarily_unavailable"
	switch {
	case errors.Is(err, errProviderKey):
		status, code = 424, "provider_access"
	case errors.Is(err, errProviderLimit):
		status, code = 429, "provider_limit"
	case errors.Is(err, errProviderFormat):
		status, code = 422, "provider_result"
	case errors.Is(err, errBackupSize):
		status, code = http.StatusRequestEntityTooLarge, "backup_size_limit"
	case errors.Is(err, errBackupQuota):
		status, code = http.StatusInsufficientStorage, "backup_storage_quota"
	case errors.Is(err, errBadRequest):
		status, code = http.StatusBadRequest, "invalid_request"
	case errors.Is(err, errUnauthorized):
		status, code = http.StatusUnauthorized, "invalid_session"
	case errors.Is(err, ErrForbidden):
		status, code = http.StatusForbidden, "access_denied"
	case errors.Is(err, ErrConflict):
		status, code = http.StatusConflict, "conflict"
	case errors.Is(err, errLiveQuota):
		status, code = http.StatusTooManyRequests, "daily_quota"
		w.Header().Set("Retry-After", strconv.Itoa(utcQuotaDelay(time.Now())))
	case errors.Is(err, errLiveBusy):
		status, code = http.StatusServiceUnavailable, "processing"
	case errors.Is(err, ErrNotFound):
		status, code = http.StatusNotFound, "not_found"
	}
	if status == http.StatusServiceUnavailable {
		if errors.Is(err, errLiveBusy) {
			w.Header().Set("Retry-After", "60")
		} else {
			w.Header().Set("Retry-After", "3")
		}
	}
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(map[string]string{"error": code})
}
