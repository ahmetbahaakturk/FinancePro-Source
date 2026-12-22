package main

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"financepro/personalpayments/internal/modelreport"
)

func TestEvaluationReadOnlyRoute(t *testing.T) {
	path := "/model-evaluation"
	h := testAPI(&apiTestStore{})
	for _, tc := range []struct {
		method, path, body string
		status             int
	}{
		{"GET", path, "", 200}, {"GET", path, "private input", 400},
		{"GET", path + "?input=fake", "", 400}, {"POST", path, "", 405},
	} {
		w := request(h, tc.method, tc.path, tc.body)
		if w.Code != tc.status || strings.Contains(w.Body.String(), "private input") {
			t.Fatalf("%s %s: HTTP %d", tc.method, tc.path, w.Code)
		}
		if w.Code == 200 {
			var v evaluationView
			if w.Header().Get("Cache-Control") != "no-store" || json.Unmarshal(w.Body.Bytes(), &v) != nil ||
				v.State != "not_evaluated" || v.EvaluatedAt != nil || v.Total == 0 || v.Passed != 0 {
				t.Fatal("unexpected untested status")
			}
		}
	}
	w := httptest.NewRecorder()
	h.ServeHTTP(w, httptest.NewRequest(http.MethodGet, path, nil))
	if w.Code != 401 || request(testAPI(&apiTestStore{verifyErr: ErrForbidden}), "GET", path, "").Code != 403 {
		t.Fatal("status requires both an owner session and a registered installation")
	}
}

func TestEvaluationRequiresMatchingRun(t *testing.T) {
	path := filepath.Join(t.TempDir(), "luna.json")
	names, err := evaluationNames()
	if err != nil {
		t.Fatal(err)
	}
	results := make(map[string]bool, len(names))
	for name := range names {
		results[name] = true
	}
	verify := func(state string, passed int) {
		t.Helper()
		v, err := readEvaluation(path)
		if err != nil || v.State != state || v.Passed != passed || v.Total != len(names) ||
			(state == "not_evaluated") != (v.EvaluatedAt == nil) {
			t.Fatalf("got %+v, %v", v, err)
		}
	}
	save := func(model, digest string) {
		t.Helper()
		if err := modelreport.Write(path, model, results, digest); err != nil {
			t.Fatal(err)
		}
	}
	verify("not_evaluated", 0)
	save(evaluationModel, activeSuiteDigest)
	verify("passed", len(names))
	for name := range results {
		results[name] = false
		break
	}
	save(evaluationModel, activeSuiteDigest)
	verify("failed", len(names)-1)
	save(evaluationModel, strings.Repeat("0", 64))
	verify("not_evaluated", 0)
	save("gpt-6.2-sol", activeSuiteDigest)
	if _, err = readEvaluation(path); err == nil {
		t.Fatal("reported other model as Luna")
	}
	for name := range results {
		delete(results, name)
		break
	}
	save(evaluationModel, activeSuiteDigest)
	if _, err = readEvaluation(path); err == nil {
		t.Fatal("partial run accepted")
	}
	for _, input := range []string{"{}", strings.Repeat("a", 33000), "not json"} {
		if os.WriteFile(path, []byte(input), 0600) != nil {
			t.Fatal("cannot write test report")
		}
		if _, err = readEvaluation(path); err == nil {
			t.Fatal("corrupt report accepted")
		}
	}
}
