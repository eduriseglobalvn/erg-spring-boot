package main

import (
	"context"
	"fmt"
	"log"
	"regexp"
	"strings"
)

// Bug reports from the teachers' Zalo group. The bot sees a message there only when it is mentioned or replied to.

// Also without marks, or with the marks as separate characters.
var bugRe = regexp.MustCompile(`(?is)b[aá]\p{Mn}*o\s*l[oôỗ]\p{Mn}*i\b[\s:,.-]*(.*)`)

const teacherUsage = "Để báo lỗi, thầy cô nhắc tên BOT rồi ghi: báo lỗi + nội dung.\nVí dụ: báo lỗi lớp 6/1 không nộp được bài Unit 3."

// teacherMessage answers one message of the teachers' group: a bug report becomes an issue, anything else gets the usage.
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
	// Anyone on the internet reads the issues of a public repository, and a report can name a student: there the issue
	// holds only the number, and the words go to the Telegram chat. Not knowing counts as public.
	private, err := b.gh.Private(ctx, repo)
	if err != nil {
		log.Printf("zalo: chưa biết repo có riêng tư không: %v", err)
	}
	title, body := "[BUG][GV báo] Lỗi giáo viên báo qua Zalo", "Nội dung nằm trong Telegram vận hành, vì repo này công khai."
	if private {
		title = "[BUG][GV báo] " + clip(strings.Join(strings.Fields(what), " "), 100)
		// A zero-width space after @ keeps a chat name from notifying a GitHub user.
		body = strings.ReplaceAll(fmt.Sprintf("%s báo trong nhóm Zalo giáo viên:\n\n%s", from, what), "@", "@\u200b")
		if photo != "" {
			body += "\n\nẢnh: " + photo
		}
	}
	i, err := b.gh.Report(ctx, repo, title, body)
	if err != nil {
		log.Printf("zalo: tạo issue cho giáo viên lỗi: %v", err)
		return failed
	}
	html := fmt.Sprintf("🐞 <b>Lỗi số %d</b>, %s báo:\n%s", i.Number, esc(from), esc(clip(what, 3000)))
	if photo != "" {
		html += fmt.Sprintf("\n<a href=\"%s\">Xem ảnh</a>", esc(photo))
	}
	b.notifyTelegram(ctx, "GIÁO VIÊN BÁO LỖI", html)
	return fmt.Sprintf("Đã ghi lỗi số %d. Khi sửa xong, BOT sẽ báo trong nhóm này.", i.Number)
}
