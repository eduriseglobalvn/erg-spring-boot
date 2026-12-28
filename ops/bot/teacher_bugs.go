package main

import (
	"context"
	"fmt"
	"log"
	"net/http"
	"net/url"
	"slices"
	"strconv"
	"strings"
	"sync"
	"time"
)

// Tells the chat that reported a bug that it is fixed. A person closes the issue as completed; the message waits
// until production runs everything that was in dev at that moment, so "fixed" is never said before teachers can see it.

const (
	bugLabel   = "gv-bao-loi"
	bugsFixed  = "✅ LỖI THẦY CÔ BÁO ĐÃ SỬA XONG, ĐÃ LÊN TRANG THẬT"
	bugsFooter = "Thầy cô thử lại giúp. Nếu còn lỗi, nhắc tên BOT rồi ghi: /bug + nội dung."
	bugTitle   = "[BUG][GV báo] "
	// The title of reports made before 28/12/2026 noon, which held only the number.
	bugTitlePublic = bugTitle + "Lỗi giáo viên báo qua Zalo"
)

// bugReport is what the bot keeps on the server about a report, since a public issue does not name who reported it.
type bugReport struct {
	Chat string `json:"chat"`
	From string `json:"from"`
	What string `json:"what"`
}

type bugLog struct {
	path string
	mu   sync.Mutex
}

func (l *bugLog) load() (map[string]bugReport, error) {
	bugs := map[string]bugReport{}
	return bugs, readJSON(l.path, &bugs)
}

func (l *bugLog) add(number int, r bugReport) error {
	l.mu.Lock()
	defer l.mu.Unlock()
	bugs, err := l.load()
	if err != nil {
		return err // never write over a file that could not be read
	}
	bugs[strconv.Itoa(number)] = r
	return writeJSON(l.path, bugs)
}

func (l *bugLog) all() (map[string]bugReport, error) {
	l.mu.Lock()
	defer l.mu.Unlock()
	return l.load()
}

type fixedBug struct {
	Number   int       `json:"number"`
	Title    string    `json:"title"`
	Reason   string    `json:"state_reason"`
	ClosedAt time.Time `json:"closed_at"`
	Pull     *struct{} `json:"pull_request"`
}

// FixedBugs lists the teachers' reports closed as completed that were touched since then, oldest first.
func (g *GH) FixedBugs(ctx context.Context, repo string, since time.Time) ([]fixedBug, error) {
	var issues, fixed []fixedBug
	err := g.send(ctx, http.MethodGet, fmt.Sprintf("/repos/%s/%s/issues?state=closed&sort=created&direction=asc&per_page=100&labels=%s&since=%s",
		g.org, repo, bugLabel, url.QueryEscape(since.UTC().Format(time.RFC3339))), nil, &issues)
	for _, i := range issues {
		if i.Pull == nil && i.Reason == "completed" {
			fixed = append(fixed, i)
		}
	}
	return fixed, err
}

// DevAt is the newest commit dev had at a moment.
func (g *GH) DevAt(ctx context.Context, repo string, at time.Time) (string, error) {
	var commits []struct {
		SHA string `json:"sha"`
	}
	if err := g.send(ctx, http.MethodGet, fmt.Sprintf("/repos/%s/%s/commits?sha=dev&per_page=1&until=%s",
		g.org, repo, url.QueryEscape(at.UTC().Format(time.RFC3339))), nil, &commits); err != nil {
		return "", err
	}
	if len(commits) == 0 {
		return "", fmt.Errorf("%s: không có commit nào trên dev trước %s", repo, at.Format(time.RFC3339))
	}
	return commits[0].SHA, nil
}

// bugIsLive looks at every repository, because an issue does not tell which one its fix went to.
func (b *Bot) bugIsLive(ctx context.Context, bug fixedBug, deployed func(context.Context, string) (string, error)) (bool, error) {
	for _, repo := range b.cfg.GitHubRepos {
		head, err := deployed(ctx, repo)
		if err != nil { // in the middle of a deploy: the next round knows
			log.Printf("teacher bugs: %v", err)
			return false, nil
		}
		sha, err := b.gh.DevAt(ctx, repo, bug.ClosedAt)
		if err != nil {
			return false, err
		}
		if live, err := b.gh.Contains(ctx, repo, head, sha); err != nil || !live {
			return false, err
		}
	}
	return true, nil
}

// teacherBugsFixed answers each group whose report is fixed and live, once each time the issue is closed. It shares
// NoticeLog with teacherNotices, so both run in the same goroutine.
func (b *Bot) teacherBugsFixed(ctx context.Context, now time.Time, deployed func(context.Context, string) (string, error)) error {
	if b.gh == nil {
		return nil
	}
	sent := map[string]string{}
	if err := readJSON(b.cfg.NoticeLog, &sent); err != nil {
		return err
	}
	fixed, err := b.gh.FixedBugs(ctx, b.cfg.GitHubRepos[0], now.Add(-noticeWindow))
	if err != nil {
		return err
	}
	reports, err := b.bugs.all()
	if err != nil {
		return err
	}
	// A report made by hand on GitHub has no chat, so the teachers' groups get it.
	teachers := b.groups.of(kindLMS)
	chats := slices.Clone(teachers)
	for _, r := range reports {
		if !slices.Contains(chats, r.Chat) {
			chats = append(chats, r.Chat)
		}
	}
	live := map[int]bool{}
	for _, chat := range chats {
		message, keys := bugsFixed, []string(nil)
		for _, bug := range fixed {
			report, known := reports[strconv.Itoa(bug.Number)]
			key := fmt.Sprintf("%s bug#%d %s", chat, bug.Number, bug.ClosedAt.UTC().Format(time.RFC3339))
			if sent[key] != "" || known && report.Chat != chat || !known && !slices.Contains(teachers, chat) {
				continue
			}
			if _, checked := live[bug.Number]; !checked {
				if live[bug.Number], err = b.bugIsLive(ctx, bug, deployed); err != nil {
					return err
				}
			}
			if !live[bug.Number] {
				continue
			}
			line := fmt.Sprintf("Lỗi số %d", bug.Number)
			if known {
				line += fmt.Sprintf(", %s báo: %s", report.From, report.What)
			} else if bug.Title != bugTitlePublic { // written by hand
				line += ": " + strings.TrimPrefix(bug.Title, bugTitle)
			}
			message, keys = message+"\n\n"+esc(line), append(keys, key)
		}
		if len(keys) == 0 {
			continue
		}
		if err := b.zalo.Send(ctx, chat, message+"\n\n"+bugsFooter); err != nil {
			return err
		}
		for _, key := range keys {
			sent[key] = bugsFixed
		}
		if err := writeJSON(b.cfg.NoticeLog, sent); err != nil {
			return err
		}
	}
	return nil
}
