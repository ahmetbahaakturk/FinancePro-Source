package main

import (
	"context"
	"crypto/cipher"
	"crypto/hmac"
	"crypto/sha256"
	"encoding/json"
	"mime"
	"net/http"
	"time"
)

type messageStore interface {
	stageMessage(context.Context, installation, string, []byte, []byte, int) ([]byte, error)
	promoteMessage(context.Context, installation, string, []byte) error
	deliveryPage(context.Context, installation, int64) (deliveryPage, error)
	nextMessage(context.Context) (pendingMessageID, error)
	leaseLive(context.Context, installation, string, []byte) (liveLease, error)
	writeLiveReceipt(context.Context, installation, string, int64, []byte) error
}
type messageService struct {
	providers *providerSettings
	store     messageStore
	interpret messageModel
	queue     *queueEncryption
}

// The server stores a replayable result. Only a request from the same installation can reopen it.
func receiptCipher(secret string) (cipher.AEAD, error) {
	return aesEnvelope(receiptKey(secret))
}

func receiptKey(secret string) []byte {
	mac := hmac.New(sha256.New, []byte(secret))
	mac.Write([]byte("financepro/payment-result/v2"))
	return mac.Sum(nil)
}

func (a *api) messageBatch(w http.ResponseWriter, r *http.Request, inst installation) error {
	return a.acceptMessage(w, r, inst, false)
}
func (a *api) enqueueMessage(w http.ResponseWriter, r *http.Request, inst installation) error {
	return a.acceptMessage(w, r, inst, true)
}
func (a *api) acceptMessage(w http.ResponseWriter, r *http.Request, inst installation, async bool) error {
	id := r.PathValue("batch")
	mt, _, err := mime.ParseMediaType(r.Header.Get("Content-Type"))
	var in messageInput
	if !validID(id) || err != nil || mt != "application/json" || strictJSON(http.MaxBytesReader(w, r.Body, maxLiveRequest), &in) != nil || !in.valid() {
		return errBadRequest
	}
	if a.messages == nil {
		return errAuthUnavailable
	}
	data, _ := json.Marshal(in.Events)
	digest := sha256.Sum256(append([]byte("payment-notices-v2/"), data...))
	label := []byte(inst.OwnerID + "/" + inst.ID + "/" + id)
	subkey := receiptKey(r.Header.Get("X-Installation-Secret"))
	job, err := json.Marshal(queuedMessage{Input: in, ReceiptKey: subkey})
	if err != nil {
		return err
	}
	pending := a.messages.queue.Seal(nil, nil, job, label)
	old, err := a.messages.store.stageMessage(r.Context(), inst, id, digest[:], pending, len(in.Events))
	if err != nil {
		return err
	}
	if len(old) > 0 {
		// Older completed receipts lacked event headers. A retry supplies them without another model call.
		key, err := aesEnvelope(subkey)
		if err != nil {
			return err
		}
		data, err := key.Open(nil, nil, old, label)
		if err != nil {
			return errLiveResult
		}
		var checked messageDecision
		if err = json.Unmarshal(data, &checked); err != nil {
			return err
		}
		delivery, err := a.messages.sealDelivery(label, in, checked)
		if err != nil {
			return err
		}
		if err = a.messages.store.promoteMessage(r.Context(), inst, id, delivery); err != nil {
			return err
		}
	}
	if async {
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(http.StatusAccepted)
		return json.NewEncoder(w).Encode(map[string]string{"batch_id": id})
	}
	ctx, cancel := context.WithTimeout(context.WithoutCancel(r.Context()), 50*time.Second)
	defer cancel()
	sealed := old
	if len(sealed) == 0 {
		sealed, err = a.messages.classifyQueued(ctx, pendingMessageID{inst, id, digest[:]})
		if err != nil {
			return err
		}
	}
	key, err := aesEnvelope(subkey)
	if err != nil {
		return err
	}
	decision, err := key.Open(nil, nil, sealed, label)
	if err != nil {
		return errLiveResult
	}
	var d messageDecision
	if json.Unmarshal(decision, &d) != nil {
		return errLiveResult
	}
	w.Header().Set("Content-Type", "application/json")
	return json.NewEncoder(w).Encode(struct {
		Batch string `json:"batch_id"`
		messageDecision
	}{id, d})
}
