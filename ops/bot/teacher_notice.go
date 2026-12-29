package main

import (
	"context"
	"errors"
	"fmt"
	"log"
	"net/http"
	"net/url"
	"os"
	"regexp"
	"slices"
	"strings"
	"time"
)

// Tells the teachers' groups what was fixed or changed, and whether it is live. The text is the "## Tin cho giáo viên"
// section of a merged pull request. A release (a pull request into main) sends it by itself; any other pull request only
// with noticeLabel, which goes on after the owner approved that text. "Live" is read from what runs on this server, so a deploy that failed is never announced.

const (
	noticeLabel   = "bao-giao-vien"
	noticePending = "🛠 ĐÃ SỬA XONG, CHỜ LÊN TRANG THẬT"
	noticeLive    = "✅ ĐÃ LÊN TRANG THẬT"
	// A pull request not touched for this long is no longer looked at, so a group that registers later is not
	// flooded with old notices, and the log stays short.
	noticeWindow = 30 * 24 * time.Hour
)

// Releases merged before this went out by label, erg-system#621 the last, and must not go out by themselves.
var releasesFrom = time.Date(2026, 12, 29, 15, 2, 0, 0, time.UTC)

var (
	noticeHeadRe = regexp.MustCompile(`(?im)^##[ \t]+Tin cho giáo viên[ \t]*$`)
	noticeEndRe  = regexp.MustCompile(`(?m)^(#{1,2}[ \t]|---+[ \t]*$)`)
	commentRe    = regexp.MustCompile(`(?s)<!--.*?-->`)
	bulletRe     = regexp.MustCompile(`(?m)^[ \t]*[-*] `)
	shaRe        = regexp.MustCompile(`^[0-9a-f]{40}$`)
)

// teacherNote is the section's text, without Markdown marks.
func teacherNote(body string) string {
	body = commentRe.ReplaceAllString(strings.ReplaceAll(body, "\r\n", "\n"), "")
	at := noticeHeadRe.FindStringIndex(body)
	if at == nil {
		return ""
	}
	note := body[at[1]:]
	if end := noticeEndRe.FindStringIndex(note); end != nil {
		note = note[:end[0]]
	}
	note = bulletRe.ReplaceAllString(strings.ReplaceAll(note, "**", ""), "• ")
	return strings.TrimSpace(blankRe.ReplaceAllString(note, "\n\n"))
}

type noticePull struct {
	Number   int       `json:"number"`
	Body     string    `json:"body"`
	MergedAt time.Time `json:"merged_at"` // zero when it was closed without a merge
	MergeSHA string    `json:"merge_commit_sha"`
	Base     struct {
		Ref string `json:"ref"`
	} `json:"base"`
}

func (p noticePull) release() bool { return p.Base.Ref == "main" }

// NoticePulls lists the merged pull requests that have something to tell: those with the notice label that were touched
// since then, oldest first, then the releases merged since then that have a text.
func (g *GH) NoticePulls(ctx context.Context, repo string, since time.Time) ([]noticePull, error) {
	var issues []struct {
		Number int       `json:"number"`
		Pull   *struct{} `json:"pull_request"`
	}
	path := fmt.Sprintf("/repos/%s/%s", g.org, repo)
	if err := g.send(ctx, http.MethodGet, path+"/issues?state=closed&sort=created&direction=asc&per_page=100&labels="+noticeLabel+
		"&since="+url.QueryEscape(since.UTC().Format(time.RFC3339)), nil, &issues); err != nil {
		return nil, err
	}
	var pulls []noticePull
	for _, i := range issues {
		if i.Pull == nil {
			continue
		}
		var p noticePull
		if err := g.send(ctx, http.MethodGet, fmt.Sprintf("%s/pulls/%d", path, i.Number), nil, &p); err != nil {
			return nil, err
		}
		if !p.MergedAt.IsZero() {
			pulls = append(pulls, p)
		}
	}

	if since.Before(releasesFrom) {
		since = releasesFrom
	}
	var releases []noticePull
	if err := g.send(ctx, http.MethodGet, path+"/pulls?state=closed&base=main&sort=updated&direction=desc&per_page=50", nil, &releases); err != nil {
		return nil, err
	}
	slices.SortFunc(releases, func(x, y noticePull) int { return x.MergedAt.Compare(y.MergedAt) })
	for _, p := range releases {
		labelled := slices.ContainsFunc(pulls, func(l noticePull) bool { return l.Number == p.Number })
		if !labelled && p.release() && p.MergedAt.After(since) && teacherNote(p.Body) != "" {
			pulls = append(pulls, p)
		}
	}
	return pulls, nil
}

// Contains tells whether commit head holds commit sha.
func (g *GH) Contains(ctx context.Context, repo, head, sha string) (bool, error) {
	var out struct {
		Status string `json:"status"`
	}
	err := g.send(ctx, http.MethodGet, fmt.Sprintf("/repos/%s/%s/compare/%s...%s?per_page=1", g.org, repo, head, sha), nil, &out)
	return out.Status == "behind" || out.Status == "identical", err
}

// deployedCommit is what production runs of a repository.
func (b *Bot) deployedCommit(ctx context.Context, repo string) (string, error) {
	var out string
	if repo == "erg-system" {
		raw, err := os.ReadFile(b.cfg.FEDeployed)
		if err != nil {
			return "", err
		}
		out = string(raw)
	} else {
		var err error
		out, err = run(ctx, 15*time.Second, "docker", "inspect", "--format",
			`{{if eq .State.Health.Status "healthy"}}{{index .Config.Labels "org.opencontainers.image.revision"}}{{end}}`, b.cfg.Project+"-backend-1")
		if err != nil {
			return "", fmt.Errorf("docker inspect: %s", firstLine(out))
		}
	}
	if out = strings.TrimSpace(out); !shaRe.MatchString(out) {
		return "", fmt.Errorf("chưa biết bản đang chạy của %s", repo)
	}
	return out, nil
}

// teacherNotices sends what each teachers' group has not had yet: one message for what waits, one for what is live.
func (b *Bot) teacherNotices(ctx context.Context, now time.Time, deployed func(context.Context, string) (string, error)) error {
	chats := b.groups.of(kindLMS)
	if b.gh == nil || len(chats) == 0 {
		return nil
	}
	sent := map[string]string{} // "<chat> <repo>#<number>" → the heading it went out under
	if err := readJSON(b.cfg.NoticeLog, &sent); err != nil {
		return err
	}
	type notice struct{ key, text, head string }
	var notices []notice
	for _, repo := range b.cfg.GitHubRepos {
		pulls, err := b.gh.NoticePulls(ctx, repo, now.Add(-noticeWindow))
		if err != nil {
			return err
		}
		if len(pulls) == 0 {
			continue
		}
		head, err := deployed(ctx, repo)
		if err != nil { // in the middle of a deploy: the next round knows
			log.Printf("teacher notice: %v", err)
			continue
		}
		for _, p := range pulls {
			text := teacherNote(p.Body)
			if text == "" {
				log.Printf("teacher notice: %s#%d có nhãn %s nhưng không có mục Tin cho giáo viên", repo, p.Number, noticeLabel)
				continue
			}
			live, err := b.gh.Contains(ctx, repo, head, p.MergeSHA)
			if err != nil {
				return err
			}
			n := notice{fmt.Sprintf("%s#%d", repo, p.Number), text, noticePending}
			if live {
				n.head = noticeLive
			} else if p.release() { // live within minutes, so it is told once, not twice
				continue
			}
			notices = append(notices, n)
		}
	}
	for _, chat := range chats {
		for _, head := range []string{noticePending, noticeLive} {
			message, keys := head, []string(nil)
			for _, n := range notices {
				// Once live, always live: a rollback does not bring "chờ lên trang thật" back.
				if key := chat + " " + n.key; n.head == head && sent[key] != head && sent[key] != noticeLive {
					message, keys = message+"\n\n"+esc(n.text), append(keys, key)
				}
			}
			if len(keys) == 0 {
				continue
			}
			if err := b.zalo.Send(ctx, chat, message); err != nil {
				return err
			}
			for _, key := range keys {
				sent[key] = head
			}
			if err := writeJSON(b.cfg.NoticeLog, sent); err != nil {
				return err
			}
		}
	}
	return nil
}

func (b *Bot) watchTeacherNotices(ctx context.Context) {
	last := ""
	for ctx.Err() == nil {
		cctx, cancel := context.WithTimeout(ctx, 2*time.Minute)
		err := errors.Join(b.teacherNotices(cctx, time.Now(), b.deployedCommit), b.teacherBugsFixed(cctx, time.Now(), b.deployedCommit))
		cancel()
		if err != nil && err.Error() != last { // the same failure every round is said once
			log.Printf("teacher notice: %v", err)
			b.notifyTelegram(ctx, "TIN GIÁO VIÊN", "⚠️ Chưa gửi được tin vào nhóm LMS: "+esc(err.Error()))
		}
		if last = ""; err != nil {
			last = err.Error()
		}
		sleep(ctx, 2*time.Minute)
	}
}
