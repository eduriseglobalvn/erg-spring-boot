package main

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

const noticeBody = "## What\ncode\n\n## Tin cho giáo viên\r\n<!-- nháp -->\n**Lỗi số 12** đã sửa.\n- Điểm < 5 vẫn hiện\n\n## Checks\nok"

func TestTeacherNoteReadsOnlyItsSection(t *testing.T) {
	for body, want := range map[string]string{
		noticeBody:   "Lỗi số 12 đã sửa.\n• Điểm < 5 vẫn hiện",
		"## What\nx": "",
		"":           "",
		"## Tin cho giáo viên\nA\n\n---\n_footer_": "A",
	} {
		if got := teacherNote(body); got != want {
			t.Errorf("teacherNote(%q) = %q, want %q", body, got, want)
		}
	}
}

func TestRegisterGroup(t *testing.T) {
	b := &Bot{cfg: Config{ZaloChatID: "main"}, groups: &zaloGroups{path: filepath.Join(t.TempDir(), "g.json")}}
	if got := b.registerGroup("main", "GROUP", []string{"lms"}); !strings.Contains(got, "Notification chính") || b.groups.kind("main") != "" {
		t.Errorf("the main group must stay as it is: %q", got)
	}
	if b.registerGroup("u1", "PRIVATE", []string{"lms"}); b.groups.kind("u1") != "" {
		t.Error("a private chat must not register")
	}
	b.registerGroup("g1", "GROUP", []string{"LMS"})
	b.registerGroup("g2", "GROUP", []string{"notification"})
	if b.groups.kind("g1") != kindLMS || strings.Join(b.groups.of(kindServer), ",") != "g2" {
		t.Error("registration was not kept")
	}
	if got := b.registerGroup("g1", "GROUP", nil); !strings.Contains(got, "đang nhận: LMS") || b.groups.kind("g1") != kindLMS {
		t.Errorf("without a kind it only tells: %q", got)
	}
	if b.registerGroup("g1", "GROUP", []string{"huy"}); b.groups.kind("g1") != "" {
		t.Error("huy must remove the group")
	}
}

func TestOnlyAllowedPeopleRegisterAGroup(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) { _, _ = w.Write([]byte(`{"ok":true}`)) }))
	defer srv.Close()
	dir := t.TempDir()
	b := &Bot{cfg: Config{ZaloAllowed: map[string]bool{"boss": true}}, zalo: NewZalo("T", srv.URL),
		audit: &Audit{path: filepath.Join(dir, "audit.log")}, groups: &zaloGroups{path: filepath.Join(dir, "g.json")}}
	say := func(from string) {
		var u zUpdate
		u.Message.From.ID, u.Message.Chat.ID, u.Message.Chat.ChatType, u.Message.Text = from, "g1", "GROUP", "@ERG Bot /register lms"
		b.handleZalo(context.Background(), u)
	}
	if say("teacher"); b.groups.kind("g1") != "" {
		t.Fatal("anyone could register the group")
	}
	if say("boss"); b.groups.kind("g1") != kindLMS {
		t.Fatal("the owner could not register the group")
	}
}

func TestTeacherNoticesGoOutOncePerStep(t *testing.T) {
	live := false
	gh := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var out any
		switch p := r.URL.Path; {
		case strings.HasSuffix(p, "/issues"):
			if r.URL.Query().Get("labels") != noticeLabel {
				t.Errorf("asked for pull requests without the approval label: %s", r.URL)
			}
			out = []map[string]any{{"number": 1, "pull_request": map[string]any{}}, {"number": 2, "pull_request": map[string]any{}}, {"number": 3}}
		case strings.HasSuffix(p, "/pulls"):
			out = []any{}
		case strings.HasSuffix(p, "/pulls/1"):
			out = map[string]any{"number": 1, "merged_at": "2026-12-28T01:00:00Z", "merge_commit_sha": "m1", "body": noticeBody}
		case strings.HasSuffix(p, "/pulls/2"):
			out = map[string]any{"number": 2, "merged_at": nil, "body": "## Tin cho giáo viên\nchưa gộp"}
		case strings.Contains(p, "/compare/dep...m1"):
			out = map[string]any{"status": map[bool]string{true: "behind", false: "ahead"}[live]}
		default:
			t.Errorf("unexpected %s", p)
		}
		_ = json.NewEncoder(w).Encode(out)
	}))
	defer gh.Close()
	var got []string
	refuse := false
	zalo := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var m struct {
			ChatID string `json:"chat_id"`
			Text   string `json:"text"`
		}
		_ = json.NewDecoder(r.Body).Decode(&m)
		if refuse {
			_, _ = w.Write([]byte(`{"ok":false,"error_code":422,"description":"not permitted"}`))
			return
		}
		got = append(got, m.ChatID+": "+m.Text)
		_, _ = w.Write([]byte(`{"ok":true}`))
	}))
	defer zalo.Close()

	dir := t.TempDir()
	cfg := Config{GitHubAPI: gh.URL, GitHubOrg: "o", GitHubRepos: []string{"erg-system"}, NoticeLog: filepath.Join(dir, "n.json")}
	b := &Bot{cfg: cfg, zalo: NewZalo("T", zalo.URL), gh: NewGH(cfg), groups: &zaloGroups{path: filepath.Join(dir, "g.json")}}
	var deployErr error
	round := func() error {
		return b.teacherNotices(context.Background(), time.Now(), func(context.Context, string) (string, error) { return "dep", deployErr })
	}
	check := func(step string, want int) {
		t.Helper()
		if len(got) != want {
			t.Fatalf("%s: want %d messages, got %q", step, want, got)
		}
	}

	_ = b.groups.set("server", kindServer)
	_ = round()
	check("no teachers' group", 0)
	_ = b.groups.set("lms", kindLMS)
	refuse = true
	if round() == nil {
		t.Fatal("a refusal must be reported")
	}
	refuse, deployErr = false, errors.New("deploying")
	_ = round()
	check("live commit unknown", 0)
	deployErr = nil
	for range 2 {
		if err := round(); err != nil {
			t.Fatal(err)
		}
	}
	check("merged", 1)
	if want := fmt.Sprintf("lms: %s\n\nLỗi số 12 đã sửa.\n• Điểm < 5 vẫn hiện", noticePending); got[0] != want {
		t.Errorf("got %q, want %q", got[0], want)
	}
	live = true
	_, _ = round(), round()
	check("deployed", 2)
	if !strings.HasPrefix(got[1], "lms: "+noticeLive) {
		t.Errorf("got %q", got[1])
	}
	live = false
	_ = round()
	check("rolled back", 2)
}

func TestAReleaseIsToldByItselfOnceLive(t *testing.T) {
	release := func(number int, base, merged, sha, body string) map[string]any {
		p := map[string]any{"number": number, "base": map[string]any{"ref": base}, "merged_at": nil, "merge_commit_sha": sha, "body": body}
		if merged != "" {
			p["merged_at"] = merged
		}
		return p
	}
	const note = "## Tin cho giáo viên\n"
	labelled := release(5, "main", "2026-12-30T01:00:00Z", "m5", note+"có nhãn")
	live := map[string]bool{}
	gh := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var out any
		switch p := r.URL.Path; {
		case strings.HasSuffix(p, "/issues"):
			out = []map[string]any{{"number": 5, "pull_request": map[string]any{}}}
		case strings.HasSuffix(p, "/pulls/5"):
			out = labelled
		case strings.HasSuffix(p, "/pulls"):
			if r.URL.Query().Get("base") != "main" {
				t.Errorf("only releases go out without the label: %s", r.URL)
			}
			out = []any{
				release(7, "main", "2026-12-30T03:00:00Z", "m7", note+"bản sau"),
				release(6, "main", "2026-12-30T02:00:00Z", "m6", note+"bản trước"),
				labelled,
				release(4, "main", "2026-12-30T01:00:00Z", "m4", "## What\nkhông có tin"),
				release(3, "main", "", "m3", note+"đóng, không gộp"),
				release(621, "main", "2026-12-29T15:01:51Z", "m621", note+"đã gửi bằng nhãn"),
			}
		case strings.Contains(p, "/compare/dep..."):
			sha := p[strings.LastIndex(p, ".")+1:]
			out = map[string]any{"status": map[bool]string{true: "behind", false: "ahead"}[live[sha]]}
		default:
			t.Errorf("unexpected %s", p)
		}
		_ = json.NewEncoder(w).Encode(out)
	}))
	defer gh.Close()
	var got []string
	zalo := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var m struct {
			Text string `json:"text"`
		}
		_ = json.NewDecoder(r.Body).Decode(&m)
		got = append(got, m.Text)
		_, _ = w.Write([]byte(`{"ok":true}`))
	}))
	defer zalo.Close()
	dir := t.TempDir()
	cfg := Config{GitHubAPI: gh.URL, GitHubOrg: "o", GitHubRepos: []string{"erg-system"}, NoticeLog: filepath.Join(dir, "n.json")}
	b := &Bot{cfg: cfg, zalo: NewZalo("T", zalo.URL), gh: NewGH(cfg), groups: &zaloGroups{path: filepath.Join(dir, "g.json")}}
	_ = b.groups.set("lms", kindLMS)
	now := time.Date(2026, 12, 30, 4, 0, 0, 0, time.UTC)
	rounds := func() {
		t.Helper()
		for range 2 {
			if err := b.teacherNotices(context.Background(), now, func(context.Context, string) (string, error) { return "dep", nil }); err != nil {
				t.Fatal(err)
			}
		}
	}
	if rounds(); len(got) != 0 {
		t.Fatalf("nothing is live yet: %q", got)
	}
	live["m5"], live["m6"], live["m621"] = true, true, true
	if rounds(); len(got) != 1 || got[0] != noticeLive+"\n\ncó nhãn\n\nbản trước" {
		t.Fatalf("want one message, each release once: %q", got)
	}
	live["m7"] = true
	if rounds(); len(got) != 2 || got[1] != noticeLive+"\n\nbản sau" {
		t.Fatalf("the next release: %q", got)
	}
}
