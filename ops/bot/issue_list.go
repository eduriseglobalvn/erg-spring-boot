package main

import (
	"context"
	"fmt"
	"log"
	"net/http"
	"slices"
	"sort"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"
)

// /issue: what was reported today and what is still open, with the state of each. Every chat gets the same answer.

const (
	issuePage  = 50 // bodies come along, and send reads at most 1 MB
	issuePages = 40
	issueRows  = 15 // per section, so an answer stays readable on a phone
	issueUsage = "Cách dùng:\n/issue: hôm nay và trong tháng còn tồn\n/issue today: mọi issue tạo hôm nay\n/issue yesterday: hôm qua\n/issue 27/12: ngày bất kỳ\n/issue month: mọi issue tạo trong tháng này\n/issue open: mọi issue còn tồn"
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

// List reads the issues of a repository created since then, without pull requests, newest first.
func (g *GH) List(ctx context.Context, repo, state string, since time.Time) ([]listedIssue, error) {
	var out []listedIssue
	for page := 1; page <= issuePages; page++ {
		var got []listedIssue
		if err := g.send(ctx, http.MethodGet, fmt.Sprintf("/repos/%s/%s/issues?state=%s&sort=created&direction=desc&per_page=%d&page=%d",
			g.org, repo, state, issuePage, page), nil, &got); err != nil {
			return nil, err
		}
		for _, i := range got {
			if i.CreatedAt.Before(since) {
				return out, nil
			}
			if i.Pull == nil {
				i.repo = repo
				out = append(out, i)
			}
		}
		if len(got) < issuePage {
			return out, nil
		}
	}
	return nil, fmt.Errorf("%s: quá nhiều issue để liệt kê", repo) // rather than a list that looks whole
}

// issueDay reads "today", "yesterday", "27/12" or "27/12/2026". Without a year it is the last such day.
func issueDay(arg string, today time.Time) (time.Time, bool) {
	switch strings.ToLower(arg) {
	case "today":
		return today, true
	case "yesterday":
		return today.AddDate(0, 0, -1), true
	}
	if d, err := time.ParseInLocation("2/1/2006", arg, today.Location()); err == nil {
		return d, true
	}
	for _, year := range []int{today.Year(), today.Year() - 1} {
		if d, err := time.ParseInLocation("2/1/2006", fmt.Sprintf("%s/%d", arg, year), today.Location()); err == nil && !d.After(today) {
			return d, true
		}
	}
	return time.Time{}, false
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

// issueList answers /issue [open|month|today|yesterday|<day>]. pre draws the columns for Telegram's fixed-width text,
// which Zalo does not have.
func (b *Bot) issueList(ctx context.Context, now time.Time, args []string, pre bool,
	deployed func(context.Context, string) (string, error)) (string, error) {
	if err := b.needGH(); err != nil {
		return "", err
	}
	now = now.In(b.cfg.Location)
	today := time.Date(now.Year(), now.Month(), now.Day(), 0, 0, 0, 0, now.Location())
	month := today.AddDate(0, 0, 1-today.Day())
	all, period := false, ""
	day, end := today, today.AddDate(0, 0, 1)
	if len(args) > 0 {
		if all = strings.EqualFold(args[0], "open"); !all {
			if strings.EqualFold(args[0], "month") {
				day, period = month, "THÁNG "+now.Format("01/2006")
			} else if d, ok := issueDay(args[0], today); ok {
				day, end, period = d, d.AddDate(0, 0, 1), "NGÀY "+d.Format("02/01/2006")
			}
		}
		if len(args) > 1 || !all && period == "" {
			return issueUsage, nil
		}
	}

	var ofDay, thisMonth, older []listedIssue
	for _, repo := range b.cfg.GitHubRepos {
		var issues []listedIssue
		if period == "" {
			open, err := b.gh.List(ctx, repo, "open", time.Time{})
			if err != nil {
				return "", err
			}
			issues = open
		}
		if !all {
			state := "closed"
			if period != "" {
				state = "all"
			}
			more, err := b.gh.List(ctx, repo, state, day)
			if err != nil {
				return "", err
			}
			issues = append(issues, more...)
		}
		for _, i := range issues {
			switch {
			case !i.CreatedAt.Before(end): // after the day that was asked for
			case !i.CreatedAt.Before(day):
				ofDay = append(ofDay, i)
			case !i.CreatedAt.Before(month):
				thisMonth = append(thisMonth, i)
			default:
				older = append(older, i)
			}
		}
	}
	newestFirst := func(x, y listedIssue) int { return y.CreatedAt.Compare(x.CreatedAt) }
	slices.SortStableFunc(ofDay, newestFirst)
	states := b.closedStates(ctx, ofDay[:min(len(ofDay), issueRows)], deployed) // each may cost GitHub calls, so only those shown
	reports := map[string]bugReport{}
	if b.bugs != nil {
		var err error
		if reports, err = b.bugs.all(); err != nil {
			log.Printf("issue list: %v", err)
		}
	}
	section := func(title string, issues []listedIssue) string {
		slices.SortStableFunc(issues, newestFirst)
		rows := [][]string{{"Số", "Ngày", "Trạng thái", "Nội dung"}}
		for n, i := range issues {
			if n == issueRows {
				break
			}
			text := i.Title
			if r, ok := reports[strconv.Itoa(i.Number)]; ok && i.repo == b.cfg.GitHubRepos[0] && i.Title == bugTitlePublic {
				text = mentionRe.ReplaceAllString(Redact(r.What), "")
			}
			state := states[issueKey(i)]
			if state == "" {
				state = openState(i)
			}
			rows = append(rows, []string{repoTag(i.repo) + "#" + strconv.Itoa(i.Number), i.CreatedAt.In(now.Location()).Format("02/01"), state,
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
	head := fmt.Sprintf("📋 <b>DANH SÁCH ISSUE</b>, %s\n\n", now.Format("15:04 02/01/2006"))
	if all {
		return head + section("CÒN TỒN ĐỌNG", slices.Concat(ofDay, thisMonth, older)), nil
	}
	if period != "" {
		return head + section(period, ofDay), nil
	}
	out := head + section("HÔM NAY", ofDay) + "\n\n" + section("TRONG THÁNG CÒN TỒN (trước hôm nay)", thisMonth)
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
