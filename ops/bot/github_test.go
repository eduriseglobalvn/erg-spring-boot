package main

import (
	"context"
	"crypto/hmac"
	"crypto/sha256"
	"encoding/hex"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"
)

func sign(secret, body string) string {
	mac := hmac.New(sha256.New, []byte(secret))
	mac.Write([]byte(body))
	return "sha256=" + hex.EncodeToString(mac.Sum(nil))
}

const assignedBody = `{"action":"assigned","issue":{"number":12,"title":"Lỗi <nộp bài>","html_url":"https://github.com/o/erg-system/issues/12"},
"assignee":{"login":"an-dev"},"repository":{"name":"erg-system"},"sender":{"login":"boss"}}`

func TestCheckSignature(t *testing.T) {
	if !checkSignature("s", []byte("x"), sign("s", "x")) {
		t.Fatal("valid signature refused")
	}
	if checkSignature("s", []byte("x"), sign("other", "x")) || checkSignature("s", []byte("x"), strings.TrimPrefix(sign("s", "x"), "sha256=")) {
		t.Fatal("bad signature accepted")
	}
}

func TestGitHubHandlerChecksSignatureAndDropsRedelivery(t *testing.T) {
	b := &Bot{cfg: Config{GitHubSecret: "s", GitHubRepos: []string{"erg-system"}, GitHubStatusField: "Status"}}
	queue := make(chan *hookMsg, 4)
	h := b.githubHandler(queue)
	post := func(sig, delivery string) int {
		r := httptest.NewRequest(http.MethodPost, "/github", strings.NewReader(assignedBody))
		r.Header.Set("X-Hub-Signature-256", sig)
		r.Header.Set("X-GitHub-Event", "issues")
		r.Header.Set("X-GitHub-Delivery", delivery)
		w := httptest.NewRecorder()
		h.ServeHTTP(w, r)
		return w.Code
	}
	if c := post(sign("wrong", assignedBody), "d1"); c != http.StatusUnauthorized {
		t.Fatalf("bad signature: %d", c)
	}
	if c := post(sign("s", assignedBody), "d1"); c != http.StatusAccepted {
		t.Fatalf("good event: %d", c)
	}
	if c := post(sign("s", assignedBody), "d1"); c != http.StatusOK {
		t.Fatalf("redelivery: %d", c)
	}
	if len(queue) != 1 {
		t.Fatalf("want 1 queued message, got %d", len(queue))
	}
	w := httptest.NewRecorder()
	h.ServeHTTP(w, httptest.NewRequest(http.MethodGet, "/github", nil))
	if w.Code != http.StatusNotFound {
		t.Fatalf("GET: %d", w.Code)
	}
}

func TestParseEventIssues(t *testing.T) {
	repos := []string{"erg-system"}
	m, err := parseEvent("issues", []byte(assignedBody), repos, "Status")
	if err != nil || m == nil {
		t.Fatalf("assigned: %v %v", m, err)
	}
	if m.Topic != "GÁN ISSUE" {
		t.Errorf("topic %q", m.Topic)
	}
	for _, want := range []string{"📌", "@an-dev", "(bởi @boss)", "erg-system#12 Lỗi &lt;nộp bài&gt;", "issues/12"} {
		if !strings.Contains(m.Text, want) {
			t.Errorf("assigned text %q lacks %q", m.Text, want)
		}
	}
	closed := strings.Replace(strings.Replace(assignedBody, `"assigned"`, `"closed"`, 1), `"number":12,`, `"number":12,"state_reason":"not_planned",`, 1)
	if m, _ := parseEvent("issues", []byte(closed), repos, "Status"); m == nil || !strings.Contains(m.Text, "🚫") {
		t.Errorf("closed not_planned: %+v", m)
	}
	if m, _ := parseEvent("issues", []byte(assignedBody), []string{"erg-spring-boot"}, "Status"); m != nil {
		t.Errorf("other repo should be ignored: %+v", m)
	}
	labeled := strings.Replace(assignedBody, `"assigned"`, `"labeled"`, 1)
	if m, _ := parseEvent("issues", []byte(labeled), repos, "Status"); m != nil {
		t.Errorf("labeled should be ignored: %+v", m)
	}
}

func TestParseEventProjectStatus(t *testing.T) {
	body := func(field, kind string) []byte {
		return []byte(`{"action":"edited","projects_v2_item":{"content_node_id":"I_1","content_type":"` + kind +
			`","project_node_id":"P_1"},"changes":{"field_value":{"field_name":"` + field +
			`","from":{"name":"Todo"},"to":{"name":"Done"}}},"sender":{"login":"an-dev"}}`)
	}
	m, err := parseEvent("projects_v2_item", body("Status", "Issue"), nil, "Status")
	if err != nil || m == nil || m.NodeID != "I_1" || m.ProjectID != "P_1" || m.From != "Todo" || m.To != "Done" || m.Sender != "an-dev" {
		t.Fatalf("status change: %+v %v", m, err)
	}
	if m, _ := parseEvent("projects_v2_item", body("Priority", "Issue"), nil, "Status"); m != nil {
		t.Errorf("other field should be ignored: %+v", m)
	}
	if m, _ := parseEvent("projects_v2_item", body("Status", "DraftIssue"), nil, "Status"); m != nil {
		t.Errorf("draft should be ignored: %+v", m)
	}
}

func TestStatusText(t *testing.T) {
	it := &ghItem{Repo: "erg-system", Title: "Nộp bài", URL: "https://x/12", Number: 12, Assignees: []string{"an", "binh"}}
	got := statusText(&hookMsg{To: "Doing", Sender: "an"}, it)
	for _, want := range []string{"(trống) → Doing", "erg-system#12 Nộp bài", "👤 @an, @binh", "https://x/12"} {
		if !strings.Contains(got, want) {
			t.Errorf("%q lacks %q", got, want)
		}
	}
}

func TestParseRef(t *testing.T) {
	repos := []string{"erg-system", "erg-spring-boot"}
	cases := []struct {
		in   string
		repo string
		n    int
	}{
		{"12", "erg-system", 12},
		{"#7", "erg-system", 7},
		{"ERG-SPRING-BOOT#3", "erg-spring-boot", 3},
		{"https://github.com/eduriseglobalvn/erg-spring-boot/issues/9", "erg-spring-boot", 9},
	}
	for _, c := range cases {
		repo, n, err := parseRef(c.in, repos)
		if err != nil || repo != c.repo || n != c.n {
			t.Errorf("parseRef(%q) = %q %d %v", c.in, repo, n, err)
		}
	}
	for _, bad := range []string{"abc", "0", "khac#1"} {
		if _, _, err := parseRef(bad, repos); err == nil {
			t.Errorf("parseRef(%q) should fail", bad)
		}
	}
}

func TestResolveDevAndTitle(t *testing.T) {
	users := map[string]string{"an": "an-dev"}
	if l, err := resolveDev("An", users); err != nil || l != "an-dev" {
		t.Errorf("short name: %q %v", l, err)
	}
	if l, err := resolveDev("@x-y", users); err != nil || l != "x-y" {
		t.Errorf("@login: %q %v", l, err)
	}
	if _, err := resolveDev("binh", users); err == nil {
		t.Error("unknown name should fail")
	}
	if !titleRe.MatchString("[BUG][LMS] Không nộp được bài") || titleRe.MatchString("Không nộp được bài") || titleRe.MatchString("[Bug][LMS] x") {
		t.Error("title format check is wrong")
	}
}

func TestAlertDiffReportsStartAndEnd(t *testing.T) {
	a := Alert{Name: "DiskFull", Severity: "critical", Summary: "/ 95%", Description: "xoá bớt log", Since: time.Unix(100, 0), Fingerprint: "f1"}
	seen, msgs := alertDiff(nil, []Alert{a})
	if len(msgs) != 1 || !strings.Contains(msgs[0], "DiskFull") || !strings.Contains(msgs[0], "xoá bớt log") {
		t.Fatalf("start: %v", msgs)
	}
	a.Summary = "/ 96%"
	if _, msgs = alertDiff(seen, []Alert{a}); len(msgs) != 0 {
		t.Fatalf("still firing should be quiet: %v", msgs)
	}
	if _, msgs = alertDiff(seen, nil); len(msgs) != 1 || !strings.Contains(msgs[0], "Hết") {
		t.Fatalf("end: %v", msgs)
	}
}

func TestNotifyReachesBothChannels(t *testing.T) {
	b := &Bot{cfg: Config{NotifyChatID: 1}, out: newOutbox(), zout: newOutbox()}
	b.notify(context.Background(), "HỆ THỐNG", "a")
	b.notifyZalo(context.Background(), "CẢNH BÁO HỆ THỐNG", "b")
	if len(b.out.q) != 1 || len(b.zout.q) != 2 {
		t.Fatalf("telegram %d, zalo %d", len(b.out.q), len(b.zout.q))
	}
	if got := b.out.q[0].html; got != "<b>[THÔNG BÁO] [HỆ THỐNG]</b>\na" {
		t.Errorf("telegram label: %q", got)
	}
	if got := b.zout.q[1].html; !strings.HasPrefix(got, "<b>[THÔNG BÁO] [CẢNH BÁO HỆ THỐNG]</b>") {
		t.Errorf("zalo label: %q", got)
	}
	b.notifyTelegram(context.Background(), "ISSUE MỚI", "c")
	if len(b.out.q) != 2 || len(b.zout.q) != 2 {
		t.Errorf("a GitHub event must reach Telegram only: telegram %d, zalo %d", len(b.out.q), len(b.zout.q))
	}
	if labeled("X", "") != "" {
		t.Error("empty message must stay empty")
	}
}
