package main

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

func TestFixedBugsAreToldOnceLive(t *testing.T) {
	const closedAt = "2026-12-28T05:00:00Z"
	live := map[string]bool{}
	issue := func(n int, title, reason, closed string) map[string]any {
		return map[string]any{"number": n, "title": title, "state_reason": reason, "closed_at": closed}
	}
	issues := []map[string]any{
		issue(1, bugTitlePublic, "completed", closedAt),
		issue(2, bugTitle+"Mất số thông báo", "completed", closedAt),
		issue(4, bugTitle+"trang trắng", "completed", closedAt),
		issue(3, bugTitlePublic, "not_planned", closedAt),
	}
	gh := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		repo := strings.Split(r.URL.Path, "/")[3]
		var out any
		switch q := r.URL.Query(); {
		case strings.HasSuffix(r.URL.Path, "/issues"):
			if repo != "fe" || q.Get("labels") != bugLabel || q.Get("state") != "closed" {
				t.Errorf("unexpected %s", r.URL)
			}
			out = issues
		case strings.HasSuffix(r.URL.Path, "/commits"):
			if q.Get("sha") != "dev" || q.Get("until") == "" {
				t.Errorf("unexpected %s", r.URL)
			}
			out = []map[string]any{{"sha": "dev-" + repo}}
		case strings.HasSuffix(r.URL.Path, "/compare/dep...dev-"+repo):
			out = map[string]any{"status": map[bool]string{true: "behind", false: "ahead"}[live[repo]]}
		default:
			t.Errorf("unexpected %s", r.URL)
		}
		_ = json.NewEncoder(w).Encode(out)
	}))
	defer gh.Close()
	var got []string
	zalo := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var m struct {
			ChatID string `json:"chat_id"`
			Text   string `json:"text"`
		}
		_ = json.NewDecoder(r.Body).Decode(&m)
		got = append(got, m.ChatID+": "+m.Text)
		_, _ = w.Write([]byte(`{"ok":true}`))
	}))
	defer zalo.Close()

	dir := t.TempDir()
	cfg := Config{GitHubAPI: gh.URL, GitHubOrg: "o", GitHubRepos: []string{"fe", "be"}, NoticeLog: filepath.Join(dir, "n.json")}
	b := &Bot{cfg: cfg, zalo: NewZalo("T", zalo.URL), gh: NewGH(cfg), groups: &zaloGroups{path: filepath.Join(dir, "g.json")},
		bugs: &bugLog{path: filepath.Join(dir, "b.json")}}
	_ = b.groups.set("a", kindLMS)
	_ = b.groups.set("b", kindLMS)
	_ = b.bugs.add(4, bugReport{Chat: "server group", From: "Anh Tú", What: "trang trắng"})
	_ = b.bugs.add(1, bugReport{Chat: "a", From: "Cô Lan", What: "điểm < 5 không hiện"})
	round := func() {
		t.Helper()
		if err := b.teacherBugsFixed(context.Background(), time.Now(), func(context.Context, string) (string, error) { return "dep", nil }); err != nil {
			t.Fatal(err)
		}
	}

	round()
	live["fe"] = true
	round()
	if len(got) != 0 {
		t.Fatalf("told before both repositories were live: %q", got)
	}
	live["be"] = true
	round()
	round()
	if len(got) != 3 || !strings.HasPrefix(got[2], "server group: ") || !strings.Contains(got[2], "Anh Tú báo: trang trắng") || strings.Contains(got[2], "Lỗi số 2") {
		t.Fatalf("want one message per group, got %q", got)
	}
	if want := "a: " + bugsFixed + "\n\nLỗi số 1, Cô Lan báo: điểm < 5 không hiện\n\nLỗi số 2: Mất số thông báo\n\n" + bugsFooter; got[0] != want {
		t.Errorf("got %q, want %q", got[0], want)
	}
	if strings.Contains(got[1], "Cô Lan") || !strings.Contains(got[1], "Lỗi số 2") {
		t.Errorf("another group must not get the report: %q", got[1])
	}

	issues[0]["closed_at"] = "2026-12-29T05:00:00Z" // reopened and fixed again
	round()
	if len(got) != 4 || !strings.HasPrefix(got[3], "a: ") || strings.Contains(got[3], "Lỗi số 2") {
		t.Errorf("fixed again: %q", got)
	}
}
