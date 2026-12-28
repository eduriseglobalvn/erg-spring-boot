package main

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"strings"
	"testing"
)

func TestHTMLToTextStripsTagsAndDecodes(t *testing.T) {
	got := htmlToText("<b>a &amp; b</b>\n\n\n\n<i>c</i>")
	if got != "a & b\n\nc" {
		t.Fatalf("got %q", got)
	}
}

func TestZaloCommandDropsMention(t *testing.T) {
	for _, c := range [][2]string{{"@ERG Bot /status x", "/status x"}, {" /disk ", "/disk"}, {"xin chào", "xin chào"}} {
		if got := zaloCommand(c[0]); got != c[1] {
			t.Errorf("zaloCommand(%q) = %q, want %q", c[0], got, c[1])
		}
	}
}

func TestTeachersGroupOnlyTakesBugReports(t *testing.T) {
	var created struct {
		Title  string   `json:"title"`
		Body   string   `json:"body"`
		Labels []string `json:"labels"`
	}
	issues, repoInfo := 0, `{"private":true}`
	gh := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Method == http.MethodGet {
			_, _ = w.Write([]byte(repoInfo))
			return
		}
		issues++
		_ = json.NewDecoder(r.Body).Decode(&created)
		w.WriteHeader(http.StatusCreated)
		_, _ = w.Write([]byte(`{"number":570,"html_url":"https://github.com/o/erg-system/issues/570"}`))
	}))
	defer gh.Close()
	var replies []string
	zalo := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var m struct {
			Text string `json:"text"`
		}
		_ = json.NewDecoder(r.Body).Decode(&m)
		replies = append(replies, m.Text)
		_, _ = w.Write([]byte(`{"ok":true}`))
	}))
	defer zalo.Close()
	cfg := Config{NotifyChatID: 1, ZaloAllowed: map[string]bool{"boss": true}, GitHubAPI: gh.URL, GitHubOrg: "o", GitHubRepos: []string{"erg-system"}}
	var photos []string
	tg := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var m struct {
			Photo string `json:"photo"`
		}
		_ = json.NewDecoder(r.Body).Decode(&m)
		photos = append(photos, r.URL.Path+" "+m.Photo)
		_, _ = w.Write([]byte(`{"ok":true}`))
	}))
	defer tg.Close()
	bugs := &bugLog{path: filepath.Join(t.TempDir(), "b.json")}
	groups := &zaloGroups{path: filepath.Join(t.TempDir(), "g.json")}
	if err := groups.set("lms", kindLMS); err != nil {
		t.Fatal(err)
	}
	b := &Bot{cfg: cfg, zalo: NewZalo("T", zalo.URL), gh: NewGH(cfg), groups: groups, bugs: bugs, tg: &TG{base: tg.URL, http: tg.Client()}, out: newOutbox(), readers: map[string]func(context.Context, []string) (Reply, error){
		"status": func(context.Context, []string) (Reply, error) { return Reply{HTML: "SERVER"}, nil }}}
	say := func(text string) {
		var u zUpdate
		u.Message.From.ID, u.Message.From.DisplayName, u.Message.Chat.ID, u.Message.Text = "boss", "Cô Lan", "lms", text
		b.handleZalo(context.Background(), u)
	}

	say("@ERG Bot báo lỗi: lớp 6/1 không nộp được bài @an")
	if issues != 1 || created.Title != "[BUG][GV báo] lớp 6/1 không nộp được bài @an" || !strings.Contains(created.Body, "Cô Lan") ||
		strings.Contains(created.Body, "@an") || !strings.HasPrefix(replies[0], "Đã tạo ticket: https://github.com/o/erg-system/issues/570\n") {
		t.Fatalf("report: %d %+v %q", issues, created, replies)
	}
	say("@ERG Bot ba\u0301o lo\u0302\u0303i điểm sai") // some phones send the marks apart from the letters
	if issues != 2 {
		t.Fatal("decomposed Vietnamese was not understood")
	}
	repoInfo = `{"private":false}`
	say("@ERG Bot báo lỗi lớp 6/1 bị sai điểm, gọi lan@erg.edu.vn")
	if all := created.Title + created.Body; issues != 3 || created.Title != "[BUG][GV báo] lớp 6/1 bị sai điểm, gọi "+Redact("lan@erg.edu.vn") ||
		strings.Contains(all, "lan@") || strings.Contains(all, "Cô Lan") {
		t.Fatalf("a public issue holds the words, not who reported: %+v", created)
	}
	for in, want := range map[string]string{
		"sửa lại T2 T3 @Ngọc Lâm":            "sửa lại T2 T3",
		"nhờ @Trần Văn An xem giúp điểm":     "nhờ xem giúp điểm",
		"@an lớp 6/1 lỗi, thư a@b không gửi": "lớp 6/1 lỗi, thư a@b không gửi",
	} {
		if got := strings.TrimSpace(mentionRe.ReplaceAllString(in, "")); got != want {
			t.Errorf("mention in %q: got %q, want %q", in, got, want)
		}
	}
	if last := b.out.q[len(b.out.q)-1].html; !strings.Contains(last, "Cô Lan") || !strings.Contains(last, "bị sai điểm") || !strings.Contains(last, "570") {
		t.Fatalf("the words must reach Telegram: %q", last)
	}
	say("@ERG Bot /status") // even from someone allowed to run it elsewhere
	say("@ERG Bot báo lỗi")
	say("cảm ơn @ERG Bot")
	if issues != 3 || strings.Contains(strings.Join(replies, ""), "SERVER") || len(replies) != 6 {
		t.Fatalf("other messages: %d %q", issues, replies)
	}

	photo := func(fields string) string {
		us, err := parseZaloUpdates(json.RawMessage(`{"event_name":"message.image.received","message":{"from":{"id":"t"},"chat":{"id":"lms"}` + fields + `}}`))
		if err != nil {
			t.Fatal(err)
		}
		b.handleZalo(context.Background(), us[0])
		return b.out.q[len(b.out.q)-1].html
	}
	const words = `,"caption":"@Bot ERG Edtech báo lỗi khi hover không thấy chữ"`
	for _, link := range []string{`,"photo_url":"https://z/a.jpg?x=1"`, `,"photo":"https://z/a.jpg?x=1"`} {
		if got := photo(words + link); !strings.Contains(got, "khi hover không thấy chữ") || !strings.Contains(got, `"https://z/a.jpg?x=1"`) {
			t.Fatalf("photo with words: %q", got)
		}
	}
	if len(photos) != 2 || photos[0] != "/sendPhoto https://z/a.jpg?x=1" {
		t.Fatalf("the photo itself must reach Telegram: %q", photos)
	}
	if strings.Contains(created.Title+created.Body, "z/a.jpg") {
		t.Fatal("a public issue must not link the photo")
	}
	if got := photo(words + `,"photo":{"id":"p"}`); !strings.Contains(got, "khi hover") || strings.Contains(got, "href") {
		t.Fatalf("photo of an unknown shape: %q", got)
	}
	if got := photo(""); issues != 7 || !strings.Contains(got, "không đọc được chú thích") {
		t.Fatalf("photo without readable words: %d %q", issues, got)
	}
	photo(`,"caption":"@Bot ERG Edtech đẹp quá"`)
	if issues != 7 || replies[len(replies)-1] != teacherUsage {
		t.Fatalf("a photo that reports nothing: %d %q", issues, replies)
	}

	say("@Bot ERG Edtech /bug lớp 6/1 không mở được bài")
	if all, err := bugs.all(); err != nil || issues != 8 || all["570"] != (bugReport{Chat: "lms", From: "Cô Lan", What: "lớp 6/1 không mở được bài"}) {
		t.Fatalf("/bug: %d %+v %v", issues, all, err)
	}
	if photo(`,"caption":"@Bot ERG Edtech /bug mất chữ"`); issues != 9 {
		t.Fatal("/bug under a photo was not taken")
	}
	if say("@Bot ERG Edtech /bug"); issues != 9 || replies[len(replies)-1] != teacherUsage {
		t.Fatal("/bug alone must get the usage")
	}
}

func TestParseZaloUpdatesTakesObjectArrayOrNull(t *testing.T) {
	if u, err := parseZaloUpdates(json.RawMessage("null")); err != nil || len(u) != 0 {
		t.Fatalf("null: %v %v", u, err)
	}
	u, err := parseZaloUpdates(json.RawMessage(`{"message":{"from":{"id":"u1"},"chat":{"id":"g1"},"text":"/id"}}`))
	if err != nil || len(u) != 1 || u[0].Message.From.ID != "u1" || u[0].Message.Chat.ID != "g1" || u[0].Message.Text != "/id" {
		t.Fatalf("object: %+v %v", u, err)
	}
	if u, err := parseZaloUpdates(json.RawMessage(`[{"message":{"text":"a"}},{"message":{"text":"b"}}]`)); err != nil || len(u) != 2 {
		t.Fatalf("array: %+v %v", u, err)
	}
}

func TestZaloSendSplitsLongTextAndMarksServerErrorsTransient(t *testing.T) {
	var texts []string
	status := 200
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if !strings.HasSuffix(r.URL.Path, "/botTOKEN/sendMessage") {
			t.Errorf("path %s", r.URL.Path)
		}
		var body struct {
			ChatID string `json:"chat_id"`
			Text   string `json:"text"`
		}
		_ = json.NewDecoder(r.Body).Decode(&body)
		if body.ChatID != "g1" {
			t.Errorf("chat %q", body.ChatID)
		}
		texts = append(texts, body.Text)
		w.WriteHeader(status)
		_, _ = w.Write([]byte(`{"ok":true,"result":{}}`))
	}))
	defer srv.Close()
	z := NewZalo("TOKEN", srv.URL)

	line := strings.Repeat("a", 1500)
	if err := z.Send(context.Background(), "g1", line+"\n"+line+"\n"+line); err != nil {
		t.Fatal(err)
	}
	if len(texts) != 3 {
		t.Fatalf("want 3 messages, got %d", len(texts))
	}
	for _, s := range texts {
		if len(s) > zaloMax {
			t.Fatalf("message of %d bytes", len(s))
		}
	}

	status = 502
	if err := z.Send(context.Background(), "g1", "x"); !errors.Is(err, errTransient) {
		t.Fatalf("502 should be transient, got %v", err)
	}
}
