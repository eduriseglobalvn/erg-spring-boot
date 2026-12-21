package main

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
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
