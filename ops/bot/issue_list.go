package main

import (
	"context"
	"fmt"
	"log"
	"net/http"
	"net/url"
	"sort"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"
)

// /issue: what was reported today and what is still open, with the state of each. Every chat gets the same answer.

const (
	issuePage  = 50 // bodies come along, and send reads at most 1 MB
	issuePages = 10
	issueRows  = 15 // per section, so an answer stays readable on a phone
	issueUsage = "Cách dùng:\n/issue: hôm nay và trong tháng còn tồn\n/issue open: mọi issue còn tồn\n/issue teacher: chỉ lỗi giáo viên báo\n/issue teacher open: mọi lỗi giáo viên báo còn tồn"
)

type listedIssue struct {
	fixedBug
	State     string    `json:"state"`
	CreatedAt time.Time `json:"created_at"`
	Labels    []struct {
		Name string `json:"name"`
	} `json:"labels"`
	Assignees []struct{} `json:"assignees"`
	repo      string
}

// List reads the issues of a repository, without pull requests, newest first. An empty label means all.
func (g *GH) List(ctx context.Context, repo, state, label string, since time.Time) ([]listedIssue, error) {
	var out []listedIssue
	query := url.Values{"state": {state}, "sort": {"created"}, "direction": {"desc"}, "per_page": {strconv.Itoa(issuePage)}}
	if label != "" {
		query.Set("labels", label)
	}
	if !since.IsZero() {
		query.Set("since", since.UTC().Format(time.RFC3339))
	}
	for page := 1; page <= issuePages; page++ {
		query.Set("page", strconv.Itoa(page))
		var got []listedIssue
		if err := g.send(ctx, http.MethodGet, fmt.Sprintf("/repos/%s/%s/issues?%s", g.org, repo, query.Encode()), nil, &got); err != nil {
			return nil, err
		}
		for _, i := range got {
			if i.Pull == nil {
				i.repo = repo
				out = append(out, i)
			}
		}
		if len(got) < issuePage {
			break
		}
	}
	return out, nil
}

func openState(i listedIssue) string {
	for _, l := range i.Labels {
		switch l.Name {
		case "status:needs-decision":
			return "Chờ quyết định"
		case "status:needs-info":
			return "Cần thêm thông tin"
		}
	}
	if len(i.Assignees) > 0 {
		return "Đang làm"
	}
	return "Chưa sửa"
}

// closedStates tells the state of each closed issue. Production holds everything up to some moment of dev, so once one
// fix is live, every fix closed before it is live too and needs no further question to GitHub.
func (b *Bot) closedStates(ctx context.Context, issues []listedIssue, deployed func(context.Context, string) (string, error)) map[string]string {
	closed := make([]listedIssue, 0, len(issues))
	for _, i := range issues {
		if i.State == "closed" {
			closed = append(closed, i)
		}
	}
	sort.Slice(closed, func(x, y int) bool { return closed[x].ClosedAt.After(closed[y].ClosedAt) })
	states, live, unknown := map[string]string{}, false, false
	for _, i := range closed {
		state := "Không sửa"
		if i.Reason == "completed" {
			if !live && !unknown {
				var err error
				if live, err = b.bugIsLive(ctx, i.fixedBug, deployed); err != nil {
					log.Printf("issue list: %v", err)
					unknown = true
				}
			}
			switch {
			case live:
				state = "Đã lên trang thật"
			case unknown:
				state = "Đã sửa"
			default:
				state = "Đã sửa, chờ lên"
			}
		}
		states[issueKey(i)] = state
	}
	return states
}

func issueKey(i listedIssue) string { return i.repo + "#" + strconv.Itoa(i.Number) }

// issueList answers /issue [teacher] [open]. pre draws the columns for Telegram's fixed-width text,
// which Zalo does not have.
func (b *Bot) issueList(ctx context.Context, now time.Time, args []string, pre bool,
	deployed func(context.Context, string) (string, error)) (string, error) {
	if err := b.needGH(); err != nil {
		return "", err
	}
	all, teachers := false, false
	for _, a := range args {
		switch strings.ToLower(a) {
		case "open":
			all = true
		case "teacher":
			teachers = true
		default:
			return issueUsage, nil
		}
	}
	repos, label := b.cfg.GitHubRepos, ""
	if teachers {
		repos, label = repos[:1], bugLabel
	}
	now = now.In(b.cfg.Location)
	day := time.Date(now.Year(), now.Month(), now.Day(), 0, 0, 0, 0, now.Location())
	month := day.AddDate(0, 0, 1-day.Day())

	var today, thisMonth, older []listedIssue
	for _, repo := range repos {
		open, err := b.gh.List(ctx, repo, "open", label, time.Time{})
		if err != nil {
			return "", err
		}
		for _, i := range open {
			switch {
			case !i.CreatedAt.Before(day):
				today = append(today, i)
			case !i.CreatedAt.Before(month):
				thisMonth = append(thisMonth, i)
			default:
				older = append(older, i)
			}
		}
		if all {
			continue
		}
		closed, err := b.gh.List(ctx, repo, "closed", label, day) // closed after it was created today, so touched today
		if err != nil {
			return "", err
		}
		for _, i := range closed {
			if !i.CreatedAt.Before(day) {
				today = append(today, i)
			}
		}
	}
	states := b.closedStates(ctx, today, deployed)
	reports := map[string]bugReport{}
	if b.bugs != nil {
		var err error
		if reports, err = b.bugs.all(); err != nil {
			log.Printf("issue list: %v", err)
		}
	}
	section := func(title string, issues []listedIssue) string {
		sort.SliceStable(issues, func(x, y int) bool { return issues[x].CreatedAt.After(issues[y].CreatedAt) })
		rows := [][]string{{"Số", "Ngày", "Trạng thái", "Nội dung"}}
		for n, i := range issues {
			if n == issueRows {
				break
			}
			number, text := "#"+strconv.Itoa(i.Number), i.Title
			if !teachers {
				number = repoTag(i.repo) + number
			}
			if r, ok := reports[strconv.Itoa(i.Number)]; ok && i.repo == b.cfg.GitHubRepos[0] && i.Title == bugTitlePublic {
				text = mentionRe.ReplaceAllString(Redact(r.What), "")
			}
			state := states[issueKey(i)]
			if state == "" {
				state = openState(i)
			}
			rows = append(rows, []string{number, i.CreatedAt.In(now.Location()).Format("02/01"), state,
				clip(strings.Join(strings.Fields(strings.TrimPrefix(text, bugTitle)), " "), 60)})
		}
		head := fmt.Sprintf("<b>%s: %d</b>\n", title, len(issues))
		if len(issues) == 0 {
			return head + "Không có."
		}
		out := head + table(rows, pre)
		if more := len(issues) - issueRows; more > 0 {
			out += fmt.Sprintf("\n… còn %d mục nữa, xem trên GitHub.", more)
		}
		return out
	}
	name := "DANH SÁCH ISSUE"
	if teachers {
		name = "LỖI GIÁO VIÊN BÁO"
	}
	head := fmt.Sprintf("📋 <b>%s</b>, %s\n\n", name, now.Format("15:04 02/01/2006"))
	if all {
		return head + section("CÒN TỒN ĐỌNG", append(append(today, thisMonth...), older...)), nil
	}
	out := head + section("HÔM NAY", today) + "\n\n" + section("TRONG THÁNG CÒN TỒN (trước hôm nay)", thisMonth)
	if len(older) > 0 {
		out += fmt.Sprintf("\n\nTồn từ các tháng trước: %d. Gõ /issue open để xem hết.", len(older))
	}
	return out, nil
}

func repoTag(repo string) string {
	switch repo {
	case "erg-system":
		return "FE"
	case "erg-spring-boot":
		return "BE"
	}
	return repo
}

// table lines the columns up when pre; otherwise it only divides them.
func table(rows [][]string, pre bool) string {
	width := make([]int, len(rows[0]))
	if pre {
		for _, r := range rows {
			for c := range len(r) - 1 { // the last column needs no padding
				width[c] = max(width[c], utf8.RuneCountInString(r[c]))
			}
		}
	}
	lines := make([]string, 0, len(rows))
	for _, r := range rows {
		cells := make([]string, len(r))
		for c, text := range r {
			cells[c] = esc(text) + strings.Repeat(" ", max(0, width[c]-utf8.RuneCountInString(text)))
		}
		lines = append(lines, strings.Join(cells, " | "))
	}
	out := strings.Join(lines, "\n")
	if pre {
		return "<pre>" + out + "</pre>"
	}
	return out
}

func (b *Bot) cmdIssues(ctx context.Context, args []string) (Reply, error) {
	text, err := b.issueList(ctx, time.Now(), args, true, b.deployedCommit)
	return Reply{HTML: text}, err
}
