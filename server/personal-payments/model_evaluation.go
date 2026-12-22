package main

import (
	"bytes"
	_ "embed"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"os"
	"sync"
	"time"

	"financepro/personalpayments/internal/modelreport"
)

//go:embed cmd/model-eval/cases.json
var evaluationCases []byte

//go:embed cmd/model-eval/schema.json
var evaluationSchema []byte

//go:embed cmd/model-eval/instructions.txt
var evaluationInstructions string

const evaluationModel = "gpt-6-luna"

var activeSuiteDigest = modelreport.Fingerprint(evaluationCases, evaluationSchema, evaluationInstructions)
var errInvalidEvaluation = errors.New("invalid synthetic evaluation")

var evaluationNames = sync.OnceValues(func() (map[string]bool, error) {
	var fixtures []struct{ Name string }
	if json.Unmarshal(evaluationCases, &fixtures) != nil || len(fixtures) == 0 {
		return nil, errInvalidEvaluation
	}
	names := make(map[string]bool, len(fixtures))
	for _, fixture := range fixtures {
		if fixture.Name == "" || names[fixture.Name] {
			return nil, errInvalidEvaluation
		}
		names[fixture.Name] = true
	}
	return names, nil
})

type evaluationView struct {
	Model       string     `json:"model"`
	State       string     `json:"state"`
	Passed      int        `json:"passed"`
	Total       int        `json:"total"`
	EvaluatedAt *time.Time `json:"evaluated_at,omitempty"`
}

func (a *api) evaluation(w http.ResponseWriter, r *http.Request, _ installation) error {
	if r.ContentLength != 0 || len(r.TransferEncoding) != 0 {
		return errBadRequest
	}
	view, err := readEvaluation(a.evaluationPath)
	if err != nil {
		return err
	}
	w.Header().Set("Content-Type", "application/json")
	return json.NewEncoder(w).Encode(view)
}

// The mounted directory is administrator-controlled. Device requests cannot
// upload a report, trigger model work or supply a filesystem path.
func readEvaluation(path string) (evaluationView, error) {
	names, err := evaluationNames()
	view := evaluationView{Model: evaluationModel, State: "not_evaluated", Total: len(names)}
	if err != nil || path == "" {
		return view, err
	}
	file, err := os.Open(path)
	if errors.Is(err, os.ErrNotExist) {
		return view, nil
	}
	if err != nil {
		return view, err
	}
	defer file.Close()
	const maxBytes = 32 * 1024
	data, err := io.ReadAll(io.LimitReader(file, maxBytes+1))
	if err != nil || len(data) > maxBytes {
		return view, errInvalidEvaluation
	}
	var report modelreport.Report
	decoder := json.NewDecoder(bytes.NewReader(data))
	decoder.DisallowUnknownFields()
	if decoder.Decode(&report) != nil || decoder.Decode(new(any)) != io.EOF ||
		report.Model != evaluationModel || report.SuiteSHA256 == "" ||
		report.CompletedAt.IsZero() || report.CompletedAt.After(time.Now().Add(5*time.Minute)) {
		return view, errInvalidEvaluation
	}
	if report.SuiteSHA256 != activeSuiteDigest {
		return view, nil // The current suite has not been evaluated by this report.
	}
	if len(report.Outcomes) != len(names) {
		return view, errInvalidEvaluation
	}
	for name, passed := range report.Outcomes {
		if !names[name] {
			return view, errInvalidEvaluation
		}
		if passed {
			view.Passed++
		}
	}
	view.EvaluatedAt = &report.CompletedAt
	view.State = "failed"
	if view.Passed == view.Total {
		view.State = "passed"
	}
	return view, nil
}
