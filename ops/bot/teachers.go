package main

import (
	"context"
	"fmt"
	"log"
	"regexp"
	"strings"
)

// The teachers' Zalo group. The bot sees a message there only when it is mentioned or replied to. What was fixed and
// whether it is live comes from GitHub Actions (scripts/teacher-notice.mjs), not from here.

// Also without marks, or with the marks as separate characters.
var bugRe = regexp.MustCompile(`(?is)b[aá]\p{Mn}*o\s*l[oôỗ]\p{Mn}*i\b[\s:,.-]*(.*)`)

const teacherUsage = "Để báo lỗi, thầy cô nhắc tên BOT rồi ghi: báo lỗi + nội dung.\nVí dụ: báo lỗi lớp 6/1 không nộp được bài Unit 3."

// teacherMessage answers one message of the teachers' group: a bug report becomes an issue, anything else gets the usage.
// shortcut: text only, a photo stays in the group; attach it when Zalo documents how a bot receives group photos.
func (b *Bot) teacherMessage(ctx context.Context, from, text string) string {
	m := bugRe.FindStringSubmatch(text)
	if m == nil || strings.TrimSpace(m[1]) == "" {
		return teacherUsage
	}
	const failed = "Chưa ghi được lỗi này. Thầy cô báo giúp trong app, mục «Báo lỗi cho IT»."
	if b.gh == nil {
		log.Printf("zalo: báo lỗi của giáo viên cần BOT_GITHUB_TOKEN")
		return failed
	}
	what := strings.TrimSpace(m[1])
	title := "[BUG][GV báo] " + clip(strings.Join(strings.Fields(what), " "), 100)
	// A zero-width space after @ keeps a chat name from notifying a GitHub user.
	body := strings.ReplaceAll(fmt.Sprintf("%s báo trong nhóm Zalo giáo viên:\n\n%s", from, what), "@", "@\u200b")
	i, err := b.gh.Report(ctx, b.cfg.GitHubRepos[0], title, body)
	if err != nil {
		log.Printf("zalo: tạo issue cho giáo viên lỗi: %v", err)
		return failed
	}
	return fmt.Sprintf("Đã ghi lỗi số %d. Khi sửa xong, BOT sẽ báo trong nhóm này.", i.Number)
}
