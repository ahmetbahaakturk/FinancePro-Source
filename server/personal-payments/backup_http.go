package main

import (
	"context"
	"crypto/sha256"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"errors"
	"io"
	"mime"
	"net/http"
	"strconv"
	"strings"
	"time"
)

const backupChunkSize = 1 << 20
const backupMaxBytes = 512 << 20

var errBackupSize = errors.New("backup size limit")
var errBackupQuota = errors.New("backup storage quota")

type backupManifest struct {
	Bytes  int64    `json:"bytes,omitempty"`
	SHA256 string   `json:"sha256,omitempty"`
	Chunks []string `json:"chunks,omitempty"`
}
type backupHead struct {
	Revision int64 `json:"revision"`
	SavedAt  int64 `json:"saved_at_ms,omitempty"`
	backupManifest
}
type backupWrite struct {
	Base *int64 `json:"base_revision"`
	backupManifest
}

func (m backupManifest) valid() bool {
	if m.Bytes < 1 || m.Bytes > backupMaxBytes || !validDigest(m.SHA256) || int64(len(m.Chunks)) != (m.Bytes+backupChunkSize-1)/backupChunkSize {
		return false
	}
	for _, d := range m.Chunks {
		if !validDigest(d) {
			return false
		}
	}
	return true
}

// The bridge passes this claim check only after GoTrue verifies this exact access token and its Google owner.
func freshGoogleLogin(r *http.Request, now time.Time) bool {
	_, token, _ := strings.Cut(r.Header.Get("Authorization"), " ")
	parts := strings.Split(token, ".")
	if len(parts) != 3 || len(token) > 8192 {
		return false
	}
	payload, err := base64.RawURLEncoding.DecodeString(parts[1])
	if err != nil {
		return false
	}
	var claims struct {
		AMR []struct {
			Method    string `json:"method"`
			Timestamp int64  `json:"timestamp"`
		} `json:"amr"`
	}
	if json.Unmarshal(payload, &claims) != nil {
		return false
	}
	for _, m := range claims.AMR {
		if m.Method == "oauth" && m.Timestamp >= now.Add(-30*time.Minute).Unix() && m.Timestamp <= now.Add(time.Minute).Unix() {
			return true
		}
	}
	return false
}

type backupStore interface {
	head(context.Context, string) (backupHead, error)
	chunk(context.Context, installation, string, bool) ([]byte, int, error)
	putChunk(context.Context, installation, string, []byte) error
	commit(context.Context, installation, backupWrite) (backupHead, error)
	recover(context.Context, installation, int64, bool) (string, error)
}

func (a *api) backupRoutes(mux *http.ServeMux) {
	mux.HandleFunc("GET /backup/head", a.backupRoute(a.readBackup, false))
	mux.HandleFunc("PUT /backup/head", a.backupRoute(a.writeBackup, true))
	mux.HandleFunc("GET /backup/blobs/{digest}", a.backupRoute(a.readChunk, false))
	mux.HandleFunc("PUT /backup/blobs/{digest}", a.backupRoute(a.writeChunk, true))
	mux.HandleFunc("PUT /backup/recover", a.secure(a.recoverBackup, false))
}

func (a *api) backupRoute(next operation, registered bool) http.HandlerFunc {
	return a.secure(func(w http.ResponseWriter, r *http.Request, inst installation) error {
		if a.backups == nil {
			return errAuthUnavailable
		}
		if !registered {
			err := a.store.Verify(r.Context(), inst)
			if err != nil && (!errors.Is(err, ErrForbidden) || !freshGoogleLogin(r, time.Now())) {
				return err
			}
		}
		ctl := http.NewResponseController(w)
		_ = ctl.SetReadDeadline(time.Now().Add(120 * time.Second))
		_ = ctl.SetWriteDeadline(time.Now().Add(120 * time.Second))
		return next(w, r, inst)
	}, registered)
}

func backupJSON(w http.ResponseWriter, v any) error {
	w.Header().Set("Content-Type", "application/json")
	_ = json.NewEncoder(w).Encode(v)
	return nil
}
func backupBody(w http.ResponseWriter, r *http.Request, limit int64, mt string) ([]byte, error) {
	format, _, err := mime.ParseMediaType(r.Header.Get("Content-Type"))
	if err != nil || format != mt {
		return nil, errBadRequest
	}
	if r.ContentLength > limit {
		return nil, errBackupSize
	}
	data, err := io.ReadAll(http.MaxBytesReader(w, r.Body, limit))
	var tooBig *http.MaxBytesError
	if errors.As(err, &tooBig) {
		return nil, errBackupSize
	}
	if err != nil || len(data) == 0 {
		return nil, errBadRequest
	}
	return data, nil
}
func (a *api) readBackup(w http.ResponseWriter, r *http.Request, i installation) error {
	h, err := a.backups.head(r.Context(), i.OwnerID)
	if err != nil {
		return err
	}
	return backupJSON(w, h)
}
func (a *api) writeBackup(w http.ResponseWriter, r *http.Request, i installation) error {
	b, err := backupBody(w, r, 65536, "application/json")
	if err != nil {
		return err
	}
	var in backupWrite
	if strictJSON(strings.NewReader(string(b)), &in) != nil || in.Base == nil || *in.Base < 0 || !in.backupManifest.valid() {
		return errBadRequest
	}
	ctl := http.NewResponseController(w)
	_ = ctl.SetWriteDeadline(time.Now().Add(120 * time.Second))
	h, err := a.backups.commit(r.Context(), i, in)
	if err != nil {
		return err
	}
	return backupJSON(w, h)
}
func (a *api) recoverBackup(w http.ResponseWriter, r *http.Request, i installation) error {
	if a.backups == nil {
		return errAuthUnavailable
	}
	var body struct {
		Revision *int64 `json:"revision"`
	}
	if decode(w, r, &body) != nil || body.Revision == nil || *body.Revision < 0 {
		return errBadRequest
	}
	id, err := a.backups.recover(r.Context(), i, *body.Revision, freshGoogleLogin(r, time.Now()))
	if err != nil {
		return err
	}
	return backupJSON(w, map[string]string{"installation_id": id})
}
func (a *api) readChunk(w http.ResponseWriter, r *http.Request, i installation) error {
	d := r.PathValue("digest")
	if !validDigest(d) {
		return errBadRequest
	}
	headOnly := r.Method == "HEAD"
	data, size, err := a.backups.chunk(r.Context(), i, d, headOnly)
	if err != nil {
		return err
	}
	w.Header().Set("Content-Type", "application/octet-stream")
	w.Header().Set("Content-Length", strconv.Itoa(size))
	if !headOnly {
		_, _ = w.Write(data)
	}
	return nil
}
func (a *api) writeChunk(w http.ResponseWriter, r *http.Request, i installation) error {
	d := r.PathValue("digest")
	if !validDigest(d) {
		return errBadRequest
	}
	data, err := backupBody(w, r, backupChunkSize, "application/octet-stream")
	if err != nil {
		return err
	}
	sum := sha256.Sum256(data)
	if hex.EncodeToString(sum[:]) != d {
		return errBadRequest
	}
	if err = a.backups.putChunk(r.Context(), i, d, data); err != nil {
		return err
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}
