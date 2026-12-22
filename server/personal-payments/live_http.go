package main

import (
	"context"
	"crypto/sha256"
	"encoding/json"
	"io"
	"mime"
	"net/http"
	"time"
)

type liveModel func(context.Context, liveInput) (liveDecision, error)
type liveService struct {
	store     liveStore
	interpret liveModel
}

func strictJSON(r io.Reader, out any) error {
	d := json.NewDecoder(r)
	d.DisallowUnknownFields()
	if d.Decode(out) != nil || d.Decode(new(any)) != io.EOF {
		return errBadRequest
	}
	return nil
}
func (a *api) liveBatch(w http.ResponseWriter, r *http.Request, inst installation) error {
	id := r.PathValue("batch")
	mt, _, err := mime.ParseMediaType(r.Header.Get("Content-Type"))
	if !validID(id) || err != nil || mt != "application/json" {
		return errBadRequest
	}
	var in liveInput
	if err := strictJSON(http.MaxBytesReader(w, r.Body, maxLiveRequest), &in); err != nil || !in.valid() {
		return errBadRequest
	}
	if a.live == nil || (a.providers == nil && a.live.interpret == nil) || a.live.store == nil {
		return errAuthUnavailable
	}
	canonical, err := json.Marshal(in.Events)
	if err != nil {
		return errBadRequest
	}
	digest := sha256.Sum256(canonical)
	lease, err := a.live.store.leaseLive(r.Context(), inst, id, digest[:])
	if err != nil {
		return err
	}
	d := lease.Cached
	if d != nil {
		if err := hydrateLive(d, in); err != nil {
			return err
		}
	} else {
		// Once a call has consumed the owner's budget, finish and persist it even if the mobile connection drops.
		ctx, cancel := context.WithTimeout(context.WithoutCancel(r.Context()), 50*time.Second)
		defer cancel()
		var result liveDecision
		if a.providers != nil {
			c, e := a.providers.active(ctx, inst.OwnerID)
			if e != nil {
				return e
			}
			result, err = interpretSignalsWith(in, func(input []byte, out *liveDecision) error {
				return requestSelected(ctx, a.providers.client, c, liveInstructions, "financial_signals_v1", liveSchema, input, 3072, out)
			})
		} else {
			result, err = a.live.interpret(ctx, in)
		}
		if err != nil {
			return err
		}
		result, err = in.checked(result)
		if err != nil {
			return err
		}
		if err = a.live.store.finishLive(ctx, inst, id, lease.Fence, result); err != nil {
			return err
		}
		d = &result
	}
	w.Header().Set("Content-Type", "application/json")
	return json.NewEncoder(w).Encode(struct {
		BatchID string      `json:"batch_id"`
		Groups  []liveGroup `json:"groups"`
	}{id, d.Groups})
}
