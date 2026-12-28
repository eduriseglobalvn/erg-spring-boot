package main

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"html"
	"net/http"
	"regexp"
	"strings"
	"time"
)

// Zalo talks to the Zalo Bot API (bot-api.zaloplatforms.com), which mirrors Telegram's shape:
// POST <api>/bot<TOKEN>/<method>, answered with {ok, result} or {ok:false, error_code, description}.
type Zalo struct {
	base string
	http *http.Client
}

// zUpdate is one incoming message. Ids are strings in this API.
type zUpdate struct {
	EventName string `json:"event_name"`
	Message   struct {
		MessageID string `json:"message_id"`
		From      struct {
			ID          string `json:"id"`
			DisplayName string `json:"display_name"`
			IsBot       bool   `json:"is_bot"`
		} `json:"from"`
		Chat struct {
			ID       string `json:"id"`
			ChatType string `json:"chat_type"`
		} `json:"chat"`
		Text string `json:"text"`
		// A photo carries its words in caption, and text is empty. Zalo's documentation names the field photo and its
		// reference client photo_url; neither says what photo holds, so anything but a link is passed over.
		Caption  string          `json:"caption"`
		PhotoURL string          `json:"photo_url"`
		Photo    json.RawMessage `json:"photo"`
	} `json:"message"`
}

const zaloImageEvent = "message.image.received"

// photo tells whether the message is a photo, and its link when Zalo gave one.
func (u zUpdate) photo() (link string, is bool) {
	link = u.Message.PhotoURL
	if link == "" {
		_ = json.Unmarshal(u.Message.Photo, &link)
	}
	is = link != "" || len(u.Message.Photo) > 0 || u.EventName == zaloImageEvent
	if !strings.HasPrefix(link, "https://") {
		link = ""
	}
	return link, is
}

const zaloMax = 2000 // sendMessage takes 1-2000 characters

func NewZalo(token, api string) *Zalo {
	return &Zalo{base: strings.TrimRight(api, "/") + "/bot" + token, http: &http.Client{Timeout: 70 * time.Second}}
}

func (z *Zalo) call(ctx context.Context, method string, body any) (json.RawMessage, error) {
	raw, err := json.Marshal(body)
	if err != nil {
		return nil, err
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, z.base+"/"+method, bytes.NewReader(raw))
	if err != nil {
		return nil, err
	}
	req.Header.Set("Content-Type", "application/json")
	resp, err := z.http.Do(req)
	if err != nil {
		// The URL holds the token; never let it reach logs.
		return nil, fmt.Errorf("zalo %s: request failed: %w", method, errTransient)
	}
	defer resp.Body.Close()
	if resp.StatusCode == http.StatusTooManyRequests || resp.StatusCode >= 500 {
		return nil, fmt.Errorf("zalo %s: HTTP %d: %w", method, resp.StatusCode, errTransient)
	}
	var env struct {
		OK          bool            `json:"ok"`
		Code        int             `json:"error_code"`
		Description string          `json:"description"`
		Result      json.RawMessage `json:"result"`
	}
	if err := json.NewDecoder(resp.Body).Decode(&env); err != nil {
		return nil, fmt.Errorf("zalo %s: %v", method, err)
	}
	if !env.OK {
		if env.Code == 408 { // long poll ended with nothing new
			return nil, nil
		}
		if env.Code == 429 || env.Code >= 500 {
			return nil, fmt.Errorf("zalo %s: %d %s: %w", method, env.Code, env.Description, errTransient)
		}
		return nil, fmt.Errorf("zalo %s: %d %s", method, env.Code, env.Description)
	}
	return env.Result, nil
}

// Send posts plain text. The bot's messages are Telegram HTML, so tags are stripped and entities decoded:
// Zalo's own html mode documents only b/i/u/s and says nothing about entities.
func (z *Zalo) Send(ctx context.Context, chat, htmlText string) error {
	for _, part := range splitMessage(htmlToText(htmlText), zaloMax) {
		if part = strings.TrimSpace(part); part == "" {
			continue
		}
		if _, err := z.call(ctx, "sendMessage", map[string]any{"chat_id": chat, "text": part}); err != nil {
			return err
		}
	}
	return nil
}

// Updates long-polls for new messages. The API documents one object per call and no offset; an array is accepted too.
func (z *Zalo) Updates(ctx context.Context) ([]zUpdate, error) {
	raw, err := z.call(ctx, "getUpdates", map[string]any{"timeout": 30})
	if err != nil {
		return nil, err
	}
	return parseZaloUpdates(raw)
}

func parseZaloUpdates(raw json.RawMessage) ([]zUpdate, error) {
	raw = bytes.TrimSpace(raw)
	if len(raw) == 0 || string(raw) == "null" {
		return nil, nil
	}
	if raw[0] == '[' {
		var many []zUpdate
		return many, json.Unmarshal(raw, &many)
	}
	var one zUpdate
	if err := json.Unmarshal(raw, &one); err != nil {
		return nil, err
	}
	return []zUpdate{one}, nil
}

var (
	tagRe   = regexp.MustCompile(`<[^>]*>`)
	blankRe = regexp.MustCompile(`\n{3,}`)
)

func htmlToText(s string) string {
	s = tagRe.ReplaceAllString(s, "")
	return blankRe.ReplaceAllString(html.UnescapeString(s), "\n\n")
}

// zaloCommand drops a leading @mention ("@ERG Bot /status") so the text starts at the command.
func zaloCommand(text string) string {
	text = strings.TrimSpace(text)
	if i := strings.Index(text, "/"); i > 0 && strings.HasPrefix(text, "@") {
		return text[i:]
	}
	return text
}
