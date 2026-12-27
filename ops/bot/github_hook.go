package main

import (
	"context"
	"crypto/hmac"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log"
	"net/http"
	"strings"
	"sync"
	"time"
)

// The org webhook (events: Issues, Projects v2 items) reaches the bot through the Cloudflare tunnel at /github.
// Each event becomes one notification on Telegram.

// hookMsg is a parsed event. Issue events are ready to send (Text); a Project event carries only the item's node id,
// so it is looked up before sending.
type hookMsg struct {
	Text, Topic             string
	NodeID, ProjectID       string
	Field, From, To, Sender string
}

type ghUser struct {
	Login string `json:"login"`
}

type issuesPayload struct {
	Action string `json:"action"`
	Issue  struct {
		Number      int             `json:"number"`
		Title       string          `json:"title"`
		HTMLURL     string          `json:"html_url"`
		StateReason string          `json:"state_reason"`
		PullRequest json.RawMessage `json:"pull_request"`
	} `json:"issue"`
	Assignee   *ghUser `json:"assignee"`
	Repository struct {
		Name string `json:"name"`
	} `json:"repository"`
	Sender ghUser `json:"sender"`
}

type projectItemPayload struct {
	Action string `json:"action"`
	Item   struct {
		ContentNodeID string `json:"content_node_id"`
		ContentType   string `json:"content_type"`
		ProjectNodeID string `json:"project_node_id"`
	} `json:"projects_v2_item"`
	Changes struct {
		FieldValue *struct {
			FieldName string          `json:"field_name"`
			From      json.RawMessage `json:"from"`
			To        json.RawMessage `json:"to"`
		} `json:"field_value"`
	} `json:"changes"`
	Sender ghUser `json:"sender"`
}

// optionName reads a single-select value, which GitHub sends as {"name": ...}; a plain string or null also works.
func optionName(raw json.RawMessage) string {
	var o struct {
		Name string `json:"name"`
	}
	if json.Unmarshal(raw, &o) == nil && o.Name != "" {
		return o.Name
	}
	var s string
	_ = json.Unmarshal(raw, &s)
	return s
}

func checkSignature(secret string, body []byte, header string) bool {
	got, err := hex.DecodeString(strings.TrimPrefix(header, "sha256="))
	if err != nil || !strings.HasPrefix(header, "sha256=") {
		return false
	}
	mac := hmac.New(sha256.New, []byte(secret))
	mac.Write(body)
	return hmac.Equal(got, mac.Sum(nil))
}

// parseEvent turns a webhook into a message; nil means the event is not one the bot reports.
func parseEvent(kind string, body []byte, repos []string, statusField string) (*hookMsg, error) {
	switch kind {
	case "issues":
		var p issuesPayload
		if err := json.Unmarshal(body, &p); err != nil {
			return nil, err
		}
		known := false
		for _, r := range repos {
			known = known || strings.EqualFold(r, p.Repository.Name)
		}
		if !known {
			return nil, nil
		}
		ref := fmt.Sprintf("%s#%d %s", esc(p.Repository.Name), p.Issue.Number, esc(p.Issue.Title))
		by := " (bởi @" + esc(p.Sender.Login) + ")"
		var head, topic string
		switch p.Action {
		case "assigned", "unassigned":
			if p.Assignee == nil {
				return nil, nil
			}
			head, topic = "📌 <b>Giao việc</b> cho @"+esc(p.Assignee.Login), "GÁN ISSUE"
			if p.Action == "unassigned" {
				head, topic = "➖ <b>Bỏ giao</b> @"+esc(p.Assignee.Login), "BỎ GÁN ISSUE"
			}
		case "opened":
			head, topic = "🆕 <b>Issue mới</b>", "ISSUE MỚI"
		case "closed":
			head, topic = "✅ <b>Đã xong</b>", "ISSUE ĐÓNG"
			if p.Issue.StateReason == "not_planned" {
				head = "🚫 <b>Đóng, không làm</b>"
			}
		case "reopened":
			head, topic = "🔁 <b>Mở lại</b>", "ISSUE MỞ LẠI"
		default:
			return nil, nil
		}
		return &hookMsg{Text: head + by + "\n" + ref + "\n" + esc(p.Issue.HTMLURL), Topic: topic}, nil
	case "projects_v2_item":
		var p projectItemPayload
		if err := json.Unmarshal(body, &p); err != nil {
			return nil, err
		}
		fv := p.Changes.FieldValue
		if p.Action != "edited" || fv == nil || !strings.EqualFold(fv.FieldName, statusField) ||
			(p.Item.ContentType != "Issue" && p.Item.ContentType != "PullRequest") {
			return nil, nil
		}
		return &hookMsg{NodeID: p.Item.ContentNodeID, ProjectID: p.Item.ProjectNodeID, Field: fv.FieldName,
			From: optionName(fv.From), To: optionName(fv.To), Sender: p.Sender.Login}, nil
	}
	return nil, nil
}

func statusText(m *hookMsg, it *ghItem) string {
	blank := func(s string) string {
		if s == "" {
			return "(trống)"
		}
		return s
	}
	who := ""
	if len(it.Assignees) > 0 {
		who = "\n👤 @" + esc(strings.Join(it.Assignees, ", @"))
	}
	return fmt.Sprintf("🔄 <b>%s → %s</b> (bởi @%s)\n%s#%d %s%s\n%s", esc(blank(m.From)), esc(blank(m.To)), esc(m.Sender),
		esc(it.Repo), it.Number, esc(it.Title), who, esc(it.URL))
}

// recentSet remembers the last delivery ids, because GitHub redelivers on timeouts.
type recentSet struct {
	mu   sync.Mutex
	seen map[string]bool
	ring []string
}

func (r *recentSet) add(id string) bool {
	r.mu.Lock()
	defer r.mu.Unlock()
	if r.seen == nil {
		r.seen = map[string]bool{}
	}
	if id == "" || r.seen[id] {
		return id != ""
	}
	if len(r.ring) >= 512 {
		delete(r.seen, r.ring[0])
		r.ring = r.ring[1:]
	}
	r.seen[id], r.ring = true, append(r.ring, id)
	return false
}

func (b *Bot) githubHandler(queue chan<- *hookMsg) http.Handler {
	recent := &recentSet{}
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/github" || r.Method != http.MethodPost {
			http.NotFound(w, r)
			return
		}
		body, err := io.ReadAll(http.MaxBytesReader(w, r.Body, 1<<20))
		if err != nil {
			http.Error(w, "too large", http.StatusRequestEntityTooLarge)
			return
		}
		if !checkSignature(b.cfg.GitHubSecret, body, r.Header.Get("X-Hub-Signature-256")) {
			http.Error(w, "bad signature", http.StatusUnauthorized)
			return
		}
		kind := r.Header.Get("X-GitHub-Event")
		if kind == "ping" || recent.add(r.Header.Get("X-GitHub-Delivery")) {
			w.WriteHeader(http.StatusOK)
			return
		}
		m, err := parseEvent(kind, body, b.cfg.GitHubRepos, b.cfg.GitHubStatusField)
		if err != nil {
			http.Error(w, "bad json", http.StatusBadRequest)
			return
		}
		if m != nil {
			select {
			case queue <- m:
			default:
				http.Error(w, "busy", http.StatusServiceUnavailable)
				return
			}
		}
		w.WriteHeader(http.StatusAccepted)
	})
}

// relay sends parsed events in order, looking Project items up first.
func (b *Bot) relay(ctx context.Context, queue <-chan *hookMsg) {
	for {
		var m *hookMsg
		select {
		case <-ctx.Done():
			return
		case m = <-queue:
		}
		if m.NodeID == "" {
			b.notifyTelegram(ctx, m.Topic, m.Text)
			continue
		}
		if b.gh == nil || b.cfg.GitHubProject == 0 {
			continue // without a token the bot cannot tell which Project or issue this is
		}
		cctx, cancel := context.WithTimeout(ctx, 30*time.Second)
		meta, err := b.gh.projectMeta(cctx, false)
		var it *ghItem
		if err == nil && meta.id == m.ProjectID {
			it, err = b.gh.Item(cctx, m.NodeID)
		}
		cancel()
		if err != nil {
			log.Printf("github: tra item lỗi: %v", err)
			continue
		}
		if it != nil {
			b.notifyTelegram(ctx, "ĐỔI TRẠNG THÁI", statusText(m, it))
		}
	}
}

func (b *Bot) serveGitHub(ctx context.Context) {
	queue := make(chan *hookMsg, 100)
	go b.relay(ctx, queue)
	srv := &http.Server{Addr: b.cfg.GitHubListen, Handler: b.githubHandler(queue), ReadHeaderTimeout: 5 * time.Second}
	go func() {
		<-ctx.Done()
		_ = srv.Shutdown(context.Background())
	}()
	log.Printf("github webhook: nghe %s/github", b.cfg.GitHubListen)
	if err := srv.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
		log.Printf("github webhook: %v", err)
	}
}
