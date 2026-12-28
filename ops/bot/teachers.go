package main

import (
	"context"
	"fmt"
	"log"
	"regexp"
	"strings"
)

// Bug reports from the teachers' Zalo group. The bot sees a message there only when it is mentioned or replied to.

// "/bug", or "báo lỗi", also without marks or with the marks as separate characters.
var bugRe = regexp.MustCompile(`(?is)(?:/bug|b[aá]\p{Mn}*o\s*l[oôỗ]\p{Mn}*i)\b[\s:,.-]*(.*)`)

// mentionRe finds a person mentioned in the words: Zalo writes "@" and the display name, with nothing to mark its end, so it
// takes the capitalised words that follow.
// shortcut: a display name in lower case keeps all but its first word; use the mention's length when Zalo documents one.
var mentionRe = regexp.MustCompile(`(^|\s)@[\p{L}\p{M}\d_.]+(?:[ \t]+\p{Lu}[\p{L}\p{M}]*)*`)

const teacherUsage = "Để báo lỗi, thầy cô nhắc tên BOT rồi ghi: /bug + nội dung, có thể kèm ảnh.\nVí dụ: /bug lớp 6/1 không nộp được bài Unit 3.\nTicket ai cũng xem được, thầy cô đừng ghi họ tên học sinh.\nXem các lỗi đã báo: nhắc tên BOT rồi ghi /issue teacher"

// teacherMessage answers one message of the teachers' group, or a /bug from another group: a bug report becomes an issue, anything else gets the usage.
func (b *Bot) teacherMessage(ctx context.Context, u zUpdate) string {
	from, text := u.Message.From.DisplayName, strings.TrimSpace(u.Message.Text+"\n"+u.Message.Caption)
	photo, isPhoto := u.photo()
	what := ""
	if m := bugRe.FindStringSubmatch(text); m != nil {
		what = strings.TrimSpace(m[1])
		if what == "" && isPhoto {
			what = "(chỉ có ảnh)"
		}
	} else if isPhoto && text == "" {
		// The bot was mentioned, so there were words it could not read: keep the report rather than lose it.
		log.Printf("zalo: ảnh trong nhóm giáo viên không có chú thích đọc được (%s)", u.EventName)
		what = "(ảnh, BOT không đọc được chú thích, xem trong nhóm Zalo)"
	}
	if what == "" {
		return teacherUsage
	}
	const failed = "Chưa ghi được lỗi này. Thầy cô báo giúp trong app, mục «Báo lỗi cho IT»."
	if b.gh == nil {
		log.Printf("zalo: báo lỗi của giáo viên cần BOT_GITHUB_TOKEN")
		return failed
	}
	repo := b.cfg.GitHubRepos[0]
	// The owner chose on 28/12/2026 to have the words in the issue although anyone on the internet can read it there. Who
	// reported and the photo, which can show names, stay in Telegram. Not knowing counts as public.
	private, err := b.gh.Private(ctx, repo)
	if err != nil {
		log.Printf("zalo: chưa biết repo có riêng tư không: %v", err)
	}
	words, who, picture := strings.TrimSpace(mentionRe.ReplaceAllString(Redact(what), "")), "Giáo viên", "\n\nCó ảnh kèm theo, xem trong Telegram vận hành."
	if private {
		words, who, picture = what, from, "\n\nẢnh: "+photo
	}
	if photo == "" {
		picture = ""
	}
	title := bugTitle + clip(strings.Join(strings.Fields(words), " "), 100)
	// A zero-width space after @ keeps a chat name from notifying a GitHub user.
	body := strings.ReplaceAll(fmt.Sprintf("%s báo trong nhóm Zalo giáo viên:\n\n%s", who, words), "@", "@\u200b") + picture
	i, err := b.gh.Report(ctx, repo, title, body)
	if err != nil {
		log.Printf("zalo: tạo issue cho giáo viên lỗi: %v", err)
		return failed
	}
	if err := b.bugs.add(i.Number, bugReport{Chat: u.Message.Chat.ID, From: from, What: clip(what, 300)}); err != nil {
		log.Printf("zalo: chưa lưu được lỗi số %d: %v", i.Number, err)
	}
	html := fmt.Sprintf("🐞 <b>Lỗi số %d</b>, %s báo:\n%s", i.Number, esc(from), esc(clip(what, 3000)))
	if photo != "" {
		html += fmt.Sprintf("\n<a href=\"%s\">Xem ảnh</a>", esc(photo))
	}
	b.notifyTelegram(ctx, "GIÁO VIÊN BÁO LỖI", html)
	if photo != "" && b.tg != nil && b.cfg.NotifyChatID != 0 { // the link may stop working, the copy in Telegram stays
		if err := b.tg.SendPhoto(ctx, b.cfg.NotifyChatID, photo, fmt.Sprintf("Ảnh của lỗi số %d", i.Number)); err != nil {
			log.Printf("zalo: chưa chuyển được ảnh của lỗi số %d: %v", i.Number, err)
		}
	}
	return fmt.Sprintf("Đã tạo ticket: %s\nKhi sửa xong và lên trang thật, BOT sẽ báo lại trong nhóm này.", i.HTMLURL)
}
