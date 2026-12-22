package main

import (
	"crypto/aes"
	"crypto/cipher"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"errors"
)

type backupCipher struct {
	aead       cipher.AEAD
	addressKey []byte
}

func newBackupCipher(encoded string) (*backupCipher, error) {
	key, err := base64.StdEncoding.Strict().DecodeString(encoded)
	if err != nil || len(key) != 32 {
		return nil, errors.New("invalid backup key")
	}
	derive := func(purpose string) []byte {
		mac := hmac.New(sha256.New, key)
		mac.Write([]byte("financepro-backup-v1/" + purpose))
		return mac.Sum(nil)
	}
	block, err := aes.NewCipher(derive("encryption"))
	if err != nil {
		return nil, err
	}
	aead, err := cipher.NewGCM(block)
	if err != nil {
		return nil, err
	}
	return &backupCipher{aead: aead, addressKey: derive("lookup")}, nil
}

func (c *backupCipher) address(owner, digest string) []byte {
	mac := hmac.New(sha256.New, c.addressKey)
	mac.Write([]byte(owner + "/" + digest))
	return mac.Sum(nil)
}

func (c *backupCipher) seal(label string, data []byte) []byte {
	nonce := make([]byte, c.aead.NonceSize())
	rand.Read(nonce)
	return c.aead.Seal(nonce, nonce, data, []byte("financepro-backup-v1/"+label))
}

func (c *backupCipher) open(label string, sealed []byte) ([]byte, error) {
	n := c.aead.NonceSize()
	if len(sealed) < n+c.aead.Overhead() {
		return nil, errors.New("invalid backup envelope")
	}
	return c.aead.Open(nil, sealed[:n], sealed[n:], []byte("financepro-backup-v1/"+label))
}
