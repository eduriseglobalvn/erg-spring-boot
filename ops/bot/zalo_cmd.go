package main

import (
	"context"
	"fmt"
	"log"
	"strings"
	"time"
)

// zaloLoop takes commands from Zalo. Readers are the same as on Telegram; actions need the TOTP code typed as the
// last word (/restart backend 123456), since Zalo has no buttons.
func (b *Bot) zaloLoop(ctx context.Context) {
	for ctx.Err() == nil {
		updates, err := b.zalo.Updates(ctx)
		if err != nil {
			log.Printf("zalo getUpdates: %v", err)
			sleep(ctx, 5*time.Second)
			continue
		}
		for _, u := range updates {
			go b.handleZalo(ctx, u)
		}
	}
}

func (b *Bot) handleZalo(ctx context.Context, u zUpdate) {
	defer func() {
		if r := recover(); r != nil {
			log.Printf("panic handling zalo message: %v", r)
		}
	}()
	m := u.Message
	text := zaloCommand(m.Text)
	if m.From.IsBot {
		return
	}
	say := func(html string) {
		if err := b.zalo.Send(ctx, m.Chat.ID, html); err != nil {
			log.Printf("zalo send: %v", err)
		}
	}
	var name string
	var args []string
	if fields := strings.Fields(text); strings.HasPrefix(text, "/") {
		name, args = strings.ToLower(strings.TrimPrefix(fields[0], "/")), fields[1:]
	}
	name = commandName(name)
	// The issue commands work in every chat and for everyone, with the same answer: the issues are public on GitHub.
	if name == "issue" {
		cctx, cancel := context.WithTimeout(ctx, 2*time.Minute)
		defer cancel()
		list, err := b.issueList(cctx, time.Now(), args, false, b.deployedCommit)
		if err != nil {
			log.Printf("zalo: danh sách issue: %v", err)
			list = "Chưa lấy được danh sách lỗi, thử lại sau."
		}
		say(list)
		return
	}
	// The teachers' group runs no server command, not even for someone allowed to. Reporting works in every group, but not
	// in a private chat with a stranger, who could fill GitHub unseen.
	allowed := b.cfg.ZaloAllowed[m.From.ID]
	bug := name == "bug" || strings.HasPrefix(strings.ToLower(zaloCommand(m.Caption)), "/bug")
	if name != "id" && name != "register" && b.groups.kind(m.Chat.ID) == kindLMS ||
		bug && (allowed || strings.EqualFold(m.Chat.ChatType, "GROUP")) || name == "help" && !allowed {
		say(b.teacherMessage(ctx, u))
		return
	}
	if name == "" {
		return
	}
	if name == "id" { // open to anyone, so a new member can ask to be allowed
		say(fmt.Sprintf("user id: %s\nchat id: %s", m.From.ID, m.Chat.ID))
		return
	}
	// shortcut: the audit log keys users by Telegram's int64 id, so Zalo users are written as 0 plus "zalo:<id>" in the text.
	if !allowed {
		b.audit.Record(0, "zalo:"+m.From.ID+" "+clip(text, 80), "denied")
		return
	}
	b.audit.Record(0, "zalo:"+m.From.ID+" "+clip(text, 200), "received")
	if name == "register" {
		say(b.registerGroup(m.Chat.ID, m.Chat.ChatType, args))
		return
	}
	if read, ok := b.readers[name]; ok {
		cctx, cancel := context.WithTimeout(ctx, 2*time.Minute)
		defer cancel()
		r, err := read(cctx, args)
		if err != nil {
			say("❌ " + esc(err.Error()))
			return
		}
		if r.Doc != nil { // no files on Zalo: send the end of the output, where the newest lines are
			doc := string(r.Doc)
			if len(doc) > 3000 {
				doc = "…" + doc[len(doc)-3000:]
			}
			say(r.HTML + "\n" + esc(doc))
			return
		}
		say(r.HTML)
		return
	}
	act, ok := b.actions[name]
	if !ok {
		say("Không có lệnh /" + esc(name) + ". Gõ /help.")
		return
	}
	if b.totp == nil {
		say("Lệnh thay đổi server qua Zalo cần bật TOTP (BOT_TOTP_SECRET). Dùng Telegram.")
		return
	}
	if len(args) == 0 || !sixDigits.MatchString(args[len(args)-1]) {
		say("⚠️ Lệnh này cần mã 6 số ở cuối, vd /" + esc(name) + " " + esc(strings.Join(args, " ")) + " 123456")
		return
	}
	code := args[len(args)-1]
	a, err := act(ctx, args[:len(args)-1])
	if err != nil {
		say("❌ " + esc(err.Error()))
		return
	}
	if err := b.totp.Verify(code, time.Now()); err != nil {
		b.audit.Record(0, "zalo:"+m.From.ID+" totp "+a.Label, "rejected: "+err.Error())
		say("❌ " + esc(err.Error()))
		return
	}
	b.runAction(ctx, 0, a, say)
}
