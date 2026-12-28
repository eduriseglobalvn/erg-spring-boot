package main

import (
	"context"
	"encoding/json"
	"errors"
	"io/fs"
	"log"
	"os"
	"sort"
	"strings"
	"sync"
)

// Which kind of message each Zalo group gets, chosen in the group itself with /register.
const (
	kindLMS    = "lms"          // teachers: what was fixed or changed, and whether it is live
	kindServer = "notification" // server and deploys
)

type zaloGroups struct {
	path string
	mu   sync.Mutex
}

// readJSON leaves out as it is when the file does not exist yet.
func readJSON(path string, out any) error {
	raw, err := os.ReadFile(path)
	if errors.Is(err, fs.ErrNotExist) {
		return nil
	}
	if err != nil {
		return err
	}
	return json.Unmarshal(raw, out)
}

// writeJSON replaces the file in one step, so a crash never leaves half of it.
func writeJSON(path string, v any) error {
	raw, err := json.MarshalIndent(v, "", "  ")
	if err != nil {
		return err
	}
	if err := os.WriteFile(path+".new", raw, 0o600); err != nil {
		return err
	}
	return os.Rename(path+".new", path)
}

func (g *zaloGroups) load() (map[string]string, error) {
	kinds := map[string]string{}
	return kinds, readJSON(g.path, &kinds)
}

func (g *zaloGroups) kind(chat string) string {
	g.mu.Lock()
	defer g.mu.Unlock()
	kinds, err := g.load()
	if err != nil {
		log.Printf("zalo groups: %v", err)
	}
	return kinds[chat]
}

func (g *zaloGroups) of(kind string) []string {
	g.mu.Lock()
	defer g.mu.Unlock()
	kinds, err := g.load()
	if err != nil {
		log.Printf("zalo groups: %v", err)
	}
	var chats []string
	for chat, k := range kinds {
		if k == kind {
			chats = append(chats, chat)
		}
	}
	sort.Strings(chats)
	return chats
}

// set registers a chat for a kind; an empty kind removes it.
func (g *zaloGroups) set(chat, kind string) error {
	g.mu.Lock()
	defer g.mu.Unlock()
	kinds, err := g.load()
	if err != nil {
		return err // never write over a file that could not be read
	}
	if kind == "" {
		delete(kinds, chat)
	} else {
		kinds[chat] = kind
	}
	return writeJSON(g.path, kinds)
}

var kindLabel = map[string]string{
	kindLMS:    "LMS: đã sửa gì, đổi gì, đã lên trang thật chưa",
	kindServer: "Notification: tin máy chủ và deploy",
	"":         "chưa nhận loại tin nào",
}

// registerGroup answers /register [lms|notification|off], typed in the group it is about by an allow-listed person.
func (b *Bot) registerGroup(chat, chatType string, args []string) string {
	if strings.EqualFold(chatType, "PRIVATE") {
		return "Gõ lệnh này trong nhóm cần đăng ký, không phải trong tin nhắn riêng."
	}
	// deploy.sh, backup.sh and uptime.yml send to this group too, from the server's own settings.
	if chat == b.cfg.ZaloChatID {
		return "Nhóm này là nhóm Notification chính, nhận tin máy chủ và deploy. Muốn đổi phải sửa cấu hình trên máy chủ."
	}
	kind := ""
	if len(args) > 0 {
		kind = strings.ToLower(args[0])
	}
	switch kind {
	case kindLMS, kindServer:
	case "off", "huy":
		kind = ""
	default:
		return "Nhóm này đang nhận: " + kindLabel[b.groups.kind(chat)] +
			"\n\n/register lms: tin cho giáo viên (đã sửa gì, đã lên trang thật chưa)\n/register notification: tin máy chủ và deploy\n/register off: thôi nhận tin"
	}
	if err := b.groups.set(chat, kind); err != nil {
		log.Printf("zalo groups: %v", err)
		return "❌ Chưa lưu được, xem log của BOT."
	}
	if kind == "" {
		return "✅ Nhóm này thôi nhận tin."
	}
	return "✅ Đã đăng ký. Nhóm này nhận tin " + kindLabel[kind] + "."
}

// sendServerNotice sends to the main group, whose failures the outbox retries, then to the groups that registered.
// shortcut: a registered group that fails is logged and skipped; give each its own outbox if that ever loses something that matters.
func (b *Bot) sendServerNotice(ctx context.Context, html string) error {
	if err := b.zalo.Send(ctx, b.cfg.ZaloChatID, html); errors.Is(err, errTransient) {
		return err
	} else if err != nil {
		log.Printf("zalo send: %v", err)
	}
	for _, chat := range b.groups.of(kindServer) {
		if err := b.zalo.Send(ctx, chat, html); err != nil {
			log.Printf("zalo send: %v", err)
		}
	}
	return nil
}
