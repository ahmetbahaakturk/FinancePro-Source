// Package modelreport stores the results of completed synthetic model runs.
package modelreport

import (
	"bytes"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"os"
	"path/filepath"
	"strings"
	"time"
)

type Report struct {
	Model       string          `json:"model"`
	SuiteSHA256 string          `json:"suite_sha256"`
	CompletedAt time.Time       `json:"completed_at"`
	Outcomes    map[string]bool `json:"outcomes"`
}

// Fingerprint ties an evaluation to the exact published inputs, expected
// decisions, prompt and schema. Git may check out these files with CRLF.
func Fingerprint(fixtures, schema []byte, instructions string) string {
	hash := sha256.New()
	hash.Write([]byte("reconciliation-scoring-v2\x00"))
	for _, input := range [][]byte{fixtures, schema, []byte(instructions)} {
		hash.Write(bytes.ReplaceAll(input, []byte("\r\n"), []byte("\n")))
		hash.Write([]byte{0})
	}
	return hex.EncodeToString(hash.Sum(nil))
}

// Write replaces the previous completed run atomically. The report contains
// only synthetic case names and results, and is readable by the service UID.
func Write(path, model string, outcomes map[string]bool, suiteDigest string) error {
	if !strings.EqualFold(filepath.Ext(path), ".json") || len(outcomes) == 0 {
		return errors.New("expected a JSON report path and case results")
	}
	if model != "gpt-6-luna" && model != "gpt-6.2-sol" {
		return errors.New("unsupported evaluation model")
	}
	decoded, err := hex.DecodeString(suiteDigest)
	if err != nil || len(decoded) != sha256.Size {
		return errors.New("invalid evaluation suite fingerprint")
	}
	tmp, err := os.CreateTemp(filepath.Dir(path), ".financepro-eval-*")
	if err != nil {
		return err
	}
	defer os.Remove(tmp.Name())
	report := Report{model, suiteDigest, time.Now().UTC(), outcomes}
	err = json.NewEncoder(tmp).Encode(report)
	if err == nil {
		err = tmp.Chmod(0644)
	}
	if err == nil {
		err = tmp.Sync()
	}
	closeErr := tmp.Close()
	if err != nil {
		return err
	}
	if closeErr != nil {
		return closeErr
	}
	return os.Rename(tmp.Name(), path)
}
