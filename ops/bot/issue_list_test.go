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

func TestIssueList(t *testing.T) {
	vn := time.FixedZone("VN", 7*3600)
	now := time.Date(2026, 12, 28, 11, 40, 0, 0, vn)
	issue := func(n int, title, created, state, reason, closed string, more map[string]any) map[string]any {
		i := map[string]any{"number": n, "title": title, "created_at": created, "state": state, "state_reason": reason}
		if closed != "" {
			i["closed_at"] = closed
		}
		for k, v := range more {
			i[k] = v
		}
		return i
	}
	fe := map[string][]map[string]any{
		"open": {
			issue(9, bugTitlePublic, "2026-12-27T18:00:00Z", "open", "", "", nil), // 01:00 of 28/12 in Vietnam
			issue(8, bugTitle+"điểm < 5 mất", "2026-12-27T10:00:00Z", "open", "", "", map[string]any{"assignees": []any{map[string]any{}}}),
			issue(7, "một PR", "2026-12-28T01:00:00Z", "open", "", "", map[string]any{"pull_request": map[string]any{}}),
			issue(6, bugTitle+"lỗi cũ", "2026-11-02T10:00:00Z", "open", "", "", map[string]any{"labels": []any{map[string]any{"name": "status:needs-decision"}}}),
		},
		"closed": {
			issue(12, bugTitle+"mới sửa", "2026-12-28T01:00:00Z", "closed", "completed", "2026-12-28T04:00:00Z", nil),
			issue(11, bugTitle+"sửa sáng", "2026-12-28T01:00:00Z", "closed", "completed", "2026-12-28T02:00:00Z", nil),
			issue(10, bugTitle+"tin thử", "2026-12-28T01:00:00Z", "closed", "not_planned", "2026-12-28T03:00:00Z", nil),
			issue(5, bugTitle+"báo hôm qua", "2026-12-26T01:00:00Z", "closed", "completed", "2026-12-28T03:00:00Z", nil),
		},
	}
	gameBugAt := "2026-12-28T01:00:00Z"
	fail := false
	gh := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if fail {
			w.WriteHeader(http.StatusBadGateway)
			return
		}
		repo, q := strings.Split(r.URL.Path, "/")[3], r.URL.Query()
		var out any = []any{}
		switch {
		case strings.HasSuffix(r.URL.Path, "/issues") && repo == "erg-system":
			out = fe[q.Get("state")]
			if q.Get("state") == "all" { // newest first, as GitHub sorts them
				out = append(append([]map[string]any{}, fe["closed"][:3]...), fe["open"][0], fe["open"][1], fe["closed"][3], fe["open"][3])
			}
		case strings.HasSuffix(r.URL.Path, "/issues"):
			if q.Get("state") != "closed" {
				out = []any{issue(3, "[BUG][Game] kẹt", gameBugAt, "open", "", "", nil)}
			}
		case strings.HasSuffix(r.URL.Path, "/commits"):
			out = []map[string]any{{"sha": map[bool]string{true: "new", false: "old"}[q.Get("until") == "2026-12-28T04:00:00Z"]}}
		case strings.HasSuffix(r.URL.Path, "...new"):
			out = map[string]any{"status": "ahead"}
		case strings.HasSuffix(r.URL.Path, "...old"):
			out = map[string]any{"status": "behind"}
		default:
			t.Errorf("unexpected %s", r.URL)
		}
		_ = json.NewEncoder(w).Encode(out)
	}))
	defer gh.Close()
	cfg := Config{GitHubAPI: gh.URL, GitHubOrg: "o", GitHubRepos: []string{"erg-system", "erg-spring-boot"}, Location: vn}
	b := &Bot{cfg: cfg, gh: NewGH(cfg), bugs: &bugLog{path: filepath.Join(t.TempDir(), "b.json")}}
	_ = b.bugs.add(9, bugReport{Chat: "lms", From: "Cô Lan", What: "không chấm công được @Ngọc Lâm"})
	list := func(pre bool, args ...string) string {
		t.Helper()
		got, err := b.issueList(context.Background(), now, args, pre, func(context.Context, string) (string, error) { return "dep", nil })
		if err != nil {
			t.Fatal(err)
		}
		return got
	}

	want := `📋 DANH SÁCH ISSUE, 11:40 28/12/2026

HÔM NAY: 5
Số | Ngày | Trạng thái | Nội dung
FE#12 | 28/12 | Đã sửa, chờ lên | mới sửa
FE#11 | 28/12 | Đã lên trang thật | sửa sáng
FE#10 | 28/12 | Không sửa | tin thử
BE#3 | 28/12 | Chưa sửa | [BUG][Game] kẹt
FE#9 | 28/12 | Chưa sửa | không chấm công được

TRONG THÁNG CÒN TỒN (trước hôm nay): 1
Số | Ngày | Trạng thái | Nội dung
FE#8 | 27/12 | Đang làm | điểm < 5 mất

Tồn từ các tháng trước: 1. Gõ /issue open để xem hết.`
	if got := htmlToText(list(false)); got != want {
		t.Errorf("got:\n%s\nwant:\n%s", got, want)
	}
	if got := list(false, "OPEN"); !strings.Contains(got, "CÒN TỒN ĐỌNG: 4") || !strings.Contains(got, "FE#6 | 02/11 | Chờ quyết định | lỗi cũ") || strings.Contains(got, "#12") {
		t.Errorf("open: %s", got)
	}
	if got := list(false, "today"); !strings.Contains(got, "NGÀY 28/12/2026: 5") || strings.Contains(got, "TRONG THÁNG") {
		t.Errorf("today: %s", got)
	}
	for _, arg := range []string{"yesterday", "27/12", "27/12/2026"} {
		if got := list(false, arg); !strings.Contains(got, "NGÀY 27/12/2026: 1") || !strings.Contains(got, "FE#8") {
			t.Errorf("%s: %s", arg, got)
		}
	}
	if got := list(false, "month"); !strings.Contains(got, "THÁNG 12/2026: 7") || !strings.Contains(got, "FE#5 | 26/12 | Đã lên trang thật") || strings.Contains(got, "lỗi cũ") {
		t.Errorf("month: %s", got)
	}
	if got := list(false, "26/12"); !strings.Contains(got, "NGÀY 26/12/2026: 1") || !strings.Contains(got, "FE#5 | 26/12 | Đã lên trang thật") {
		t.Errorf("a day whose issue is closed since: %s", got)
	}
	if got := list(false, "30/12"); !strings.Contains(got, "NGÀY 30/12/2025: 0") {
		t.Errorf("a day still to come is last year's: %s", got)
	}
	for _, args := range [][]string{{"abc"}, {"32/12"}, {"open", "today"}} {
		if got := list(false, args...); got != issueUsage {
			t.Errorf("usage for %q: %s", args, got)
		}
	}
	if got := list(true); !strings.Contains(got, "BE#3  | 28/12 | Chưa sửa          | [BUG][Game] kẹt") || !strings.Contains(got, "<pre>") || !strings.Contains(got, "điểm &lt; 5") {
		t.Errorf("Telegram: %s", got)
	}

	var said string
	zalo := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var m struct {
			Text string `json:"text"`
		}
		_ = json.NewDecoder(r.Body).Decode(&m)
		said += m.Text
		_, _ = w.Write([]byte(`{"ok":true}`))
	}))
	defer zalo.Close()
	b.zalo, b.groups = NewZalo("T", zalo.URL), &zaloGroups{path: filepath.Join(t.TempDir(), "g.json")}
	b.cfg.ZaloAllowed, b.cfg.ZaloChatID = map[string]bool{"boss": true}, "main"
	_ = b.groups.set("lms", kindLMS)
	send := func(from, chat, chatType, text, caption string) string {
		var u zUpdate
		u.Message.From.ID, u.Message.Chat.ID, u.Message.Chat.ChatType, u.Message.Text, u.Message.Caption = from, chat, chatType, text, caption
		said = ""
		b.handleZalo(context.Background(), u)
		return said
	}
	gameBugAt = time.Now().UTC().Format(time.RFC3339) // the command reads the real clock and lists only this month's issues
	for _, chat := range []string{"lms", "main", "new group", "private"} {
		if got := send("anyone", chat, "GROUP", "@Bot ERG Edtech /issue", ""); !strings.Contains(got, "DANH SÁCH ISSUE") || !strings.Contains(got, "BE#3 |") {
			t.Errorf("/issue in %s: %q", chat, got)
		}
	}
	// /bug alone gets the usage, which shows that the command was taken.
	if send("anyone", "new group", "GROUP", "@Bot ERG Edtech /bug", "") != teacherUsage || send("anyone", "main", "GROUP", "", "@Bot ERG Edtech /bug") == "" ||
		send("boss", "boss", "PRIVATE", "/bug", "") != teacherUsage {
		t.Error("/bug must work in every group, and in private for allowed people")
	}
	b.audit = &Audit{path: filepath.Join(t.TempDir(), "audit.log")}
	if got := send("anyone", "anyone", "PRIVATE", "/bug spam", "") + send("anyone", "new group", "GROUP", "@Bot ERG Edtech /status", ""); got != "" {
		t.Errorf("a stranger must get nothing: %q", got)
	}

	fail = true
	if _, err := b.issueList(context.Background(), now, nil, false, nil); err == nil {
		t.Error("a failure must not look like an empty list")
	}
}
