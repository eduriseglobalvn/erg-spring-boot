package main

import (
	"context"
	"fmt"
	"regexp"
	"strconv"
	"strings"
)

// Task commands: give an issue to a dev from Zalo (or Telegram) and keep the org Project in step.

var (
	issueURLRe = regexp.MustCompile(`^https://github\.com/[^/]+/([^/]+)/(?:issues|pull)/(\d+)`)
	loginRe    = regexp.MustCompile(`^[A-Za-z0-9-]{1,39}$`)
	titleRe    = regexp.MustCompile(`^\[(BUG|Feature|UI|QA)\]\[[^\]]+\]\s*\S`)
)

// parseRef reads "12", "#12", "erg-system#12" or an issue URL; the repo must be one the bot works in.
func parseRef(s string, repos []string) (string, int, error) {
	repo, num := repos[0], strings.TrimPrefix(s, "#")
	if m := issueURLRe.FindStringSubmatch(s); m != nil {
		repo, num = m[1], m[2]
	} else if r, n, ok := strings.Cut(s, "#"); ok && r != "" {
		repo, num = r, n
	}
	n, err := strconv.Atoi(num)
	if err != nil || n <= 0 {
		return "", 0, fmt.Errorf("%q không phải số issue (vd 12, #12, erg-system#12)", s)
	}
	for _, r := range repos {
		if strings.EqualFold(r, repo) {
			return r, n, nil
		}
	}
	return "", 0, fmt.Errorf("repo %q không nằm trong BOT_GITHUB_REPOS (%s)", repo, strings.Join(repos, ", "))
}

// resolveDev turns a short name from BOT_GITHUB_USERS, or @login, into a GitHub login.
func resolveDev(s string, users map[string]string) (string, error) {
	if login, ok := users[strings.ToLower(s)]; ok {
		return login, nil
	}
	if login := strings.TrimPrefix(s, "@"); strings.HasPrefix(s, "@") && loginRe.MatchString(login) {
		return login, nil
	}
	names := make([]string, 0, len(users))
	for n := range users {
		names = append(names, n)
	}
	return "", fmt.Errorf("không biết dev %q. Dùng @login GitHub hoặc tên trong BOT_GITHUB_USERS: %s", s, strings.Join(names, ", "))
}

func (b *Bot) needGH() error {
	if b.gh == nil {
		return fmt.Errorf("bot chưa có BOT_GITHUB_TOKEN nên chưa giao việc được")
	}
	return nil
}

// toProject adds the issue to the Project and, when status is given, sets it. The answer is one line for the reply.
func (b *Bot) toProject(ctx context.Context, nodeID, status string) string {
	if b.cfg.GitHubProject == 0 {
		return "⚠️ Chưa đặt BOT_GITHUB_PROJECT_NUMBER nên chưa đưa lên Project."
	}
	item, err := b.gh.AddToProject(ctx, nodeID)
	if err != nil {
		return "⚠️ Chưa đưa lên Project: " + esc(err.Error())
	}
	if status == "" {
		return "📋 Đã có trên Project, Status giữ nguyên."
	}
	name, err := b.gh.SetStatus(ctx, item, status)
	if err != nil {
		return "⚠️ Đã lên Project nhưng chưa đổi Status: " + esc(err.Error())
	}
	return "📋 Project: Status = <b>" + esc(name) + "</b>"
}

func issueLine(repo string, i *ghIssue) string {
	return fmt.Sprintf("%s#%d %s\n%s", esc(repo), i.Number, esc(i.Title), esc(i.HTMLURL))
}

// /assign <issue> <dev> [Status]
func (b *Bot) cmdAssign(ctx context.Context, args []string) (Reply, error) {
	if err := b.needGH(); err != nil {
		return Reply{}, err
	}
	if len(args) < 2 {
		return Reply{}, fmt.Errorf("cách dùng: /assign 12 an [Doing]")
	}
	repo, n, err := parseRef(args[0], b.cfg.GitHubRepos)
	if err != nil {
		return Reply{}, err
	}
	login, err := resolveDev(args[1], b.cfg.GitHubUsers)
	if err != nil {
		return Reply{}, err
	}
	i, err := b.gh.Assign(ctx, repo, n, login)
	if err != nil {
		return Reply{}, err
	}
	return Reply{HTML: fmt.Sprintf("✅ Đã giao cho @%s\n%s\n%s", esc(login), issueLine(repo, i),
		b.toProject(ctx, i.NodeID, strings.Join(args[2:], " ")))}, nil
}

// /newtask [repo] <dev> [Loại][Module] Tiêu đề
func (b *Bot) cmdNewTask(ctx context.Context, args []string) (Reply, error) {
	if err := b.needGH(); err != nil {
		return Reply{}, err
	}
	repo := b.cfg.GitHubRepos[0]
	for _, r := range b.cfg.GitHubRepos {
		if len(args) > 0 && strings.EqualFold(args[0], r) {
			repo, args = r, args[1:]
		}
	}
	if len(args) < 2 {
		return Reply{}, fmt.Errorf("cách dùng: /newtask [repo] an [BUG][LMS] Tiêu đề")
	}
	login, err := resolveDev(args[0], b.cfg.GitHubUsers)
	if err != nil {
		return Reply{}, err
	}
	title := strings.Join(args[1:], " ")
	if !titleRe.MatchString(title) {
		return Reply{}, fmt.Errorf("tiêu đề phải dạng [BUG|Feature|UI|QA][Module] Nội dung, vd [BUG][LMS] Không nộp được bài")
	}
	i, err := b.gh.Create(ctx, repo, title, login)
	if err != nil && i == nil {
		return Reply{}, err
	}
	head := fmt.Sprintf("🆕 Đã tạo và giao cho @%s", esc(login))
	if err != nil {
		head = "⚠️ " + esc(err.Error())
	}
	return Reply{HTML: head + "\n" + issueLine(repo, i) + "\n" + b.toProject(ctx, i.NodeID, b.cfg.GitHubNewStatus)}, nil
}

// /setstatus <issue> [Status]; without a Status it lists the columns.
func (b *Bot) cmdStatusSet(ctx context.Context, args []string) (Reply, error) {
	if err := b.needGH(); err != nil {
		return Reply{}, err
	}
	if b.cfg.GitHubProject == 0 {
		return Reply{}, fmt.Errorf("chưa đặt BOT_GITHUB_PROJECT_NUMBER")
	}
	if len(args) < 2 {
		m, err := b.gh.projectMeta(ctx, true)
		if err != nil {
			return Reply{}, err
		}
		return Reply{HTML: "Cách dùng: /setstatus 12 Done\nStatus có: " + esc(strings.Join(m.names, ", "))}, nil
	}
	repo, n, err := parseRef(args[0], b.cfg.GitHubRepos)
	if err != nil {
		return Reply{}, err
	}
	i, err := b.gh.Issue(ctx, repo, n)
	if err != nil {
		return Reply{}, err
	}
	return Reply{HTML: issueLine(repo, i) + "\n" + b.toProject(ctx, i.NodeID, strings.Join(args[1:], " "))}, nil
}

// /tasks <dev>: open issues assigned to them in every repo.
func (b *Bot) cmdTasks(ctx context.Context, args []string) (Reply, error) {
	if err := b.needGH(); err != nil {
		return Reply{}, err
	}
	if len(args) < 1 {
		return Reply{}, fmt.Errorf("cách dùng: /tasks an")
	}
	login, err := resolveDev(args[0], b.cfg.GitHubUsers)
	if err != nil {
		return Reply{}, err
	}
	var s strings.Builder
	fmt.Fprintf(&s, "📋 <b>Việc đang mở của @%s</b>\n", esc(login))
	count := 0
	for _, repo := range b.cfg.GitHubRepos {
		list, err := b.gh.Open(ctx, repo, login)
		if err != nil {
			fmt.Fprintf(&s, "⚠️ %s: %s\n", esc(repo), esc(err.Error()))
			continue
		}
		for _, i := range list {
			fmt.Fprintf(&s, "• %s#%d %s\n", esc(repo), i.Number, esc(clip(i.Title, 80)))
			count++
		}
	}
	if count == 0 {
		s.WriteString("Không có việc nào đang mở.")
	}
	return Reply{HTML: s.String()}, nil
}
