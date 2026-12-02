package main

import (
	"bufio"
	"context"
	"encoding/json"
	"fmt"
	"net/http"
	"os"
	"regexp"
	"sort"
	"strconv"
	"strings"
	"time"
)

// Read-only commands that look inside containers and the host. Every program and SQL text here is fixed; the user
// only chooses a container (checked against `docker ps`), a path, or a filter word.

// Peer is a container of any compose project on the machine, named the way read commands accept it.
type Peer struct {
	Container
	Project string
}

// alias is the name a container answers to: the service for this project, "fe" for the production frontend,
// "stg-<service>" for staging.
func alias(mainProject, project, service, container string) string {
	if service == "erg-fe" {
		service = "fe"
	}
	switch {
	case project == "":
		return container
	case project == mainProject:
		return service
	case strings.HasSuffix(project, "-stg"):
		return "stg-" + service
	default:
		return service
	}
}

// All lists every container on the machine, staging and frontend included.
func (d Docker) All(ctx context.Context) ([]Peer, error) {
	out, err := run(ctx, 20*time.Second, "docker", "ps", "-a", "--format", "{{json .}}")
	if err != nil {
		return nil, fmt.Errorf("docker ps: %v: %s", err, firstLine(out))
	}
	var list []Peer
	sc := bufio.NewScanner(strings.NewReader(out))
	sc.Buffer(make([]byte, 0, 64*1024), 1024*1024)
	for sc.Scan() {
		var row struct{ Names, State, Status, Image, Labels string }
		if json.Unmarshal(sc.Bytes(), &row) != nil {
			continue
		}
		project, service := "", ""
		for _, l := range strings.Split(row.Labels, ",") {
			if v, ok := strings.CutPrefix(l, "com.docker.compose.project="); ok {
				project = v
			}
			if v, ok := strings.CutPrefix(l, "com.docker.compose.service="); ok {
				service = v
			}
		}
		list = append(list, Peer{Container{Name: row.Names, Service: alias(d.project, project, service, row.Names),
			State: row.State, Status: row.Status, Image: row.Image}, project})
	}
	sort.Slice(list, func(i, j int) bool {
		if list[i].Project != list[j].Project {
			return list[i].Project < list[j].Project
		}
		return list[i].Service < list[j].Service
	})
	return list, nil
}

// resolveAny maps a typed name to any container on the machine. Read commands use it; actions keep Docker.Resolve,
// which only knows the production project.
func (b *Bot) resolveAny(ctx context.Context, name string) (Container, error) {
	list, err := b.docker.All(ctx)
	if err != nil {
		return Container{}, err
	}
	name = strings.ToLower(strings.TrimSpace(name))
	for _, p := range list {
		if p.Service == name || p.Name == name {
			return p.Container, nil
		}
	}
	return Container{}, fmt.Errorf("không có container %q. Gõ /ps để xem tên", name)
}

func (b *Bot) target(ctx context.Context, args []string, example string) (Container, []string, error) {
	if len(args) == 0 {
		return Container{}, nil, fmt.Errorf("cần tên container, ví dụ %s. Xem tên ở /ps", example)
	}
	c, err := b.resolveAny(ctx, args[0])
	return c, args[1:], err
}

func (d Docker) Exec(ctx context.Context, name string, args ...string) (string, error) {
	out, err := run(ctx, 20*time.Second, "docker", append([]string{"exec", name}, args...)...)
	if err != nil {
		return out, fmt.Errorf("docker exec %s: %v %s", args[0], err, firstLine(out))
	}
	return out, nil
}

// textReply sends short text inline and long text as a file; both are redacted first.
func textReply(title, body, file string) Reply {
	body = Redact(strings.TrimRight(body, "\n"))
	switch {
	case body == "":
		return Reply{HTML: title + "\n(không có gì)"}
	case len(body) < 3300:
		return Reply{HTML: title + "\n" + pre(body)}
	}
	name := fmt.Sprintf("%s-%s.txt", file, time.Now().UTC().Format("20060102-150405"))
	return Reply{HTML: title, Doc: []byte(body + "\n"), DocName: name}
}

func clipLines(s string, width, limit int) string {
	lines := strings.Split(strings.TrimRight(s, "\n"), "\n")
	if limit > 0 && len(lines) > limit {
		lines = lines[:limit]
	}
	for i, l := range lines {
		lines[i] = clip(l, width)
	}
	return strings.Join(lines, "\n")
}

var longSHA = regexp.MustCompile(`[0-9a-f]{40}`)

// shortImage cuts a commit-sha tag to 8 characters so an image fits on a phone line.
func shortImage(image string) string {
	return longSHA.ReplaceAllStringFunc(image, func(m string) string { return m[:8] })
}

func (b *Bot) cmdPs(ctx context.Context, _ []string) (Reply, error) {
	list, err := b.docker.All(ctx)
	if err != nil {
		return Reply{}, err
	}
	var s strings.Builder
	s.WriteString("📦 <b>Mọi container trên máy</b>\n")
	project := "\x00"
	for _, p := range list {
		if p.Project != project {
			project = p.Project
			fmt.Fprintf(&s, "\n<b>%s</b>\n", esc(orDash(project)))
		}
		fmt.Fprintf(&s, "%s <b>%s</b> — %s\n    <code>%s</code>\n", stateIcon(p.Container), esc(p.Service), esc(p.Status), esc(shortImage(p.Image)))
	}
	s.WriteString("\nNhìn vào trong: /inside &lt;tên&gt; · /procs · /ls · /cat · /env · /logs")
	return Reply{HTML: s.String()}, nil
}

func (b *Bot) cmdProcs(ctx context.Context, args []string) (Reply, error) {
	c, _, err := b.target(ctx, args, "/procs backend")
	if err != nil {
		return Reply{}, err
	}
	out, err := run(ctx, 20*time.Second, "docker", "top", c.Name, "-eo", "pid,pcpu,pmem,etime,args")
	if err != nil {
		return Reply{}, fmt.Errorf("docker top: %s", firstLine(out))
	}
	return textReply("⚙️ <b>"+esc(c.Service)+"</b> — tiến trình đang chạy", clipLines(out, 110, 40), c.Service+"-procs"), nil
}

func (b *Bot) cmdInside(ctx context.Context, args []string) (Reply, error) {
	c, _, err := b.target(ctx, args, "/inside backend")
	if err != nil {
		return Reply{}, err
	}
	var s strings.Builder
	section := func(title, out string, err error) {
		if err != nil {
			out = "❌ " + err.Error()
		}
		fmt.Fprintf(&s, "── %s\n%s\n\n", title, strings.TrimRight(out, "\n"))
	}
	top, err := run(ctx, 20*time.Second, "docker", "top", c.Name, "-eo", "pid,pcpu,pmem,etime,args")
	section("Tiến trình", clipLines(top, 100, 15), err)
	df, err := b.docker.Exec(ctx, c.Name, "df", "-h")
	section("Ổ đĩa trong container", clipLines(df, 100, 20), err)
	mem, err := b.docker.Exec(ctx, c.Name, "free", "-m")
	section("Bộ nhớ (của cả máy, nhìn từ container)", mem, err)
	wd, err := b.docker.Exec(ctx, c.Name, "ls", "-la")
	section("Thư mục làm việc", clipLines(wd, 100, 25), err)
	return textReply("🔎 <b>"+esc(c.Service)+"</b> ("+esc(c.Name)+") — bên trong container", s.String(), c.Service+"-inside"), nil
}

func (b *Bot) cmdLs(ctx context.Context, args []string) (Reply, error) {
	c, rest, err := b.target(ctx, args, "/ls backend /app")
	if err != nil {
		return Reply{}, err
	}
	path := "."
	if len(rest) > 0 {
		path = rest[0]
	}
	out, err := b.docker.Exec(ctx, c.Name, "ls", "-la", "--", path)
	if err != nil {
		return Reply{}, err
	}
	return textReply("📂 <b>"+esc(c.Service)+"</b>:"+esc(path), out, c.Service+"-ls"), nil
}

// sensitivePath refuses files that usually hold credentials; Redact still runs over everything else.
var sensitivePath = regexp.MustCompile(`(?i)secret|passw|\.env|key|token|credential|environ|shadow|\.pem|\.p12|\.jks|\.pfx|id_rsa|htpasswd`)

func (b *Bot) cmdCat(ctx context.Context, args []string) (Reply, error) {
	c, rest, err := b.target(ctx, args, "/cat nginx /etc/nginx/nginx.conf")
	if err != nil {
		return Reply{}, err
	}
	if len(rest) == 0 || !strings.HasPrefix(rest[0], "/") {
		return Reply{}, fmt.Errorf("cần đường dẫn tuyệt đối, ví dụ /cat nginx /etc/nginx/nginx.conf")
	}
	path := rest[0]
	if sensitivePath.MatchString(path) {
		return Reply{}, fmt.Errorf("không gửi file có thể chứa mật khẩu hoặc khoá qua Telegram")
	}
	out, err := b.docker.Exec(ctx, c.Name, "head", "-c", "200000", "--", path)
	if err != nil {
		return Reply{}, err
	}
	return textReply("📄 <b>"+esc(c.Service)+"</b>:"+esc(path), out, c.Service+"-file"), nil
}

var sensitiveKey = regexp.MustCompile(`(?i)pass|secret|token|key|credential|dsn|url|uri|auth|salt|private|cookie|jwt|sign`)

// maskEnv keeps variable names and hides every value whose name hints at a secret or an address with credentials.
func maskEnv(raw string) string {
	lines := strings.Split(strings.TrimSpace(raw), "\n")
	sort.Strings(lines)
	for i, l := range lines {
		name, value, _ := strings.Cut(l, "=")
		if sensitiveKey.MatchString(name) {
			value = "***"
		}
		lines[i] = name + "=" + clip(value, 80)
	}
	return strings.Join(lines, "\n")
}

func (b *Bot) cmdEnv(ctx context.Context, args []string) (Reply, error) {
	c, _, err := b.target(ctx, args, "/env backend")
	if err != nil {
		return Reply{}, err
	}
	out, err := run(ctx, 15*time.Second, "docker", "inspect", "--format", "{{range .Config.Env}}{{println .}}{{end}}", c.Name)
	if err != nil {
		return Reply{}, fmt.Errorf("docker inspect: %s", firstLine(out))
	}
	return textReply("🧾 <b>"+esc(c.Service)+"</b> — biến môi trường (giá trị nhạy cảm đã che)", maskEnv(out), c.Service+"-env"), nil
}

// timedGet reports the status and time of one GET, or the reason it failed.
func timedGet(ctx context.Context, client *http.Client, target string) string {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, target, nil)
	if err != nil {
		return "❌ " + err.Error()
	}
	start := time.Now()
	resp, err := client.Do(req)
	if err != nil {
		msg := err.Error()
		if i := strings.LastIndex(msg, `": `); i >= 0 {
			msg = msg[i+3:] // drop the `Get "url": ` prefix
		}
		return "❌ " + clip(msg, 70)
	}
	resp.Body.Close()
	return fmt.Sprintf("%d · %d ms", resp.StatusCode, time.Since(start).Milliseconds())
}

func (b *Bot) cmdCheck(ctx context.Context, _ []string) (Reply, error) {
	const timeout = 10 * time.Second
	var s strings.Builder
	s.WriteString("🌐 <b>Kiểm tra đường vào</b> (từ chính máy chủ)\n")
	urls := append([]string{b.cfg.ProbeLocalURL, b.cfg.ProbePublicURL}, b.cfg.CheckURLs...)
	for _, u := range urls {
		if u == "" {
			continue
		}
		fmt.Fprintf(&s, "\n<code>%s</code>\n", esc(u))
		if !strings.HasPrefix(u, "https://") {
			fmt.Fprintf(&s, "   %s\n", esc(timedGet(ctx, familyClient("tcp", timeout), u)))
			continue
		}
		// The public name is tried on each route: one dead route (IPv6 on 02/12/2026) hides behind the other.
		fmt.Fprintf(&s, "   IPv4 %s\n   IPv6 %s\n", esc(timedGet(ctx, familyClient("tcp4", timeout), u)),
			esc(timedGet(ctx, familyClient("tcp6", timeout), u)))
	}
	s.WriteString("\nNgười dùng chỉ bị ảnh hưởng khi địa chỉ công khai hỏng trên CẢ hai đường. Tunnel: /tunnel")
	return Reply{HTML: s.String()}, nil
}

// journal reads the last lines of one systemd unit ("" means the kernel log).
func journal(ctx context.Context, unit string, lines int, since string) (string, error) {
	args := []string{"--no-pager", "-o", "short-iso", "-n", strconv.Itoa(lines)}
	if since != "" {
		args = append(args, "--since", "-"+since)
	}
	if unit == "" {
		args = append(args, "-k")
	} else {
		args = append(args, "-u", unit)
	}
	out, err := run(ctx, 30*time.Second, "journalctl", args...)
	if err != nil {
		return "", fmt.Errorf("journalctl: %s", firstLine(out))
	}
	return out, nil
}

// afterTag drops journald's "time host program[pid]: " prefix but keeps HH:MM.
func afterTag(line string) string {
	_, msg, ok := strings.Cut(line, "]: ")
	if !ok || len(line) < 16 {
		return line
	}
	return line[11:16] + " " + msg
}

func (b *Bot) cmdTunnel(ctx context.Context, _ []string) (Reply, error) {
	active, _ := run(ctx, 5*time.Second, "systemctl", "is-active", "cloudflared")
	icon := "🟢"
	if strings.TrimSpace(active) != "active" {
		icon = "🔴"
	}
	raw, err := journal(ctx, "cloudflared", 5000, "6h")
	if err != nil {
		return Reply{}, err
	}
	var bad []string
	for _, l := range strings.Split(raw, "\n") {
		if strings.Contains(l, " ERR ") || strings.Contains(l, " WRN ") {
			bad = append(bad, clip(afterTag(l), 220))
		}
	}
	title := fmt.Sprintf("%s <b>Cloudflare Tunnel</b>: %s · %d dòng ERR/WRN trong 6 giờ", icon, esc(strings.TrimSpace(active)), len(bad))
	if len(bad) > 15 {
		bad = bad[len(bad)-15:]
	}
	r := textReply(title, strings.Join(bad, "\n"), "cloudflared")
	if r.Doc == nil {
		r.HTML += "\nLog đầy đủ: /journal cloudflared 200 · đường mạng: /check"
	}
	return r, nil
}

var journalUnits = map[string]string{"cloudflared": "cloudflared", "docker": "docker", "bot": "erg-ops-bot", "ssh": "ssh", "kernel": ""}

func (b *Bot) cmdJournal(ctx context.Context, args []string) (Reply, error) {
	if len(args) == 0 {
		return Reply{}, fmt.Errorf("cần tên: cloudflared, docker, bot, ssh hoặc kernel. Ví dụ /journal cloudflared 200 2h")
	}
	unit, ok := journalUnits[strings.ToLower(args[0])]
	if !ok {
		return Reply{}, fmt.Errorf("chỉ xem được: cloudflared, docker, bot, ssh, kernel")
	}
	lines, since, filter := parseLogArgs(args[1:], 100)
	raw, err := journal(ctx, unit, lines, since)
	if err != nil {
		return Reply{}, err
	}
	var kept []string
	lower := strings.ToLower(filter)
	for _, l := range strings.Split(strings.TrimRight(raw, "\n"), "\n") {
		if filter == "" || strings.Contains(strings.ToLower(l), lower) {
			kept = append(kept, afterTag(l))
		}
	}
	return textReply(fmt.Sprintf("📜 <b>journal %s</b> (%d dòng)", esc(args[0]), len(kept)), strings.Join(kept, "\n"), "journal-"+strings.ToLower(args[0])), nil
}

func (b *Bot) cmdHost(ctx context.Context, _ []string) (Reply, error) {
	up, _ := run(ctx, 5*time.Second, "uptime")
	mem, _ := run(ctx, 5*time.Second, "free", "-h")
	ps, _ := run(ctx, 10*time.Second, "ps", "-eo", "pid,pcpu,pmem,etime,comm", "--sort=-pcpu")
	who, _ := run(ctx, 5*time.Second, "who")
	body := strings.TrimSpace(up) + "\n\n" + strings.TrimRight(mem, "\n") + "\n\n── Tiến trình ngốn CPU nhất\n" + clipLines(ps, 90, 13) +
		"\n\n── Đang đăng nhập\n" + orDash(strings.TrimSpace(who))
	return textReply("🖥 <b>Máy chủ</b>", body, "host"), nil
}

func (b *Bot) cmdLogins(ctx context.Context, _ []string) (Reply, error) {
	last, err := run(ctx, 10*time.Second, "last", "-n", "10", "-a")
	if err != nil {
		last = "❌ last: " + firstLine(last)
	}
	failed := 0
	if raw, err := journal(ctx, "ssh", 20000, "24h"); err == nil {
		for _, l := range strings.Split(raw, "\n") {
			if strings.Contains(l, "Failed password") || strings.Contains(l, "Invalid user") || strings.Contains(l, "authentication failure") {
				failed++
			}
		}
	}
	title := fmt.Sprintf("🔑 <b>Đăng nhập SSH</b> — %d lần thử sai trong 24 giờ", failed)
	return textReply(title, last, "logins"), nil
}

var pgQueries = map[string][3]string{
	"": {"câu truy vấn đang chạy", "pid | user | trạng thái | chờ | đã chạy | câu lệnh",
		`select pid, usename, state, coalesce(wait_event_type, '-'), to_char(now() - query_start, 'HH24:MI:SS'), left(regexp_replace(query, '\s+', ' ', 'g'), 100) from pg_stat_activity where datname = current_database() and pid <> pg_backend_pid() and state <> 'idle' order by query_start limit 20`},
	"conn": {"kết nối theo ứng dụng", "ứng dụng | trạng thái | số kết nối",
		`select coalesce(nullif(application_name, ''), '-'), coalesce(state, '-'), count(*) from pg_stat_activity where datname = current_database() group by 1, 2 order by 3 desc limit 15`},
	"locks": {"câu truy vấn đang bị chặn", "pid bị chặn | pid chặn | đã chờ | câu lệnh",
		`select blocked.pid, blocking.pid, to_char(now() - blocked.query_start, 'HH24:MI:SS'), left(regexp_replace(blocked.query, '\s+', ' ', 'g'), 90) from pg_stat_activity blocked join pg_stat_activity blocking on blocking.pid = any(pg_blocking_pids(blocked.pid)) limit 15`},
	"size": {"bảng lớn nhất", "bảng | dung lượng | dòng sống | dòng chết",
		`select relname, pg_size_pretty(pg_total_relation_size(relid)), n_live_tup, n_dead_tup from pg_stat_user_tables order by pg_total_relation_size(relid) desc limit 15`},
}

func (b *Bot) cmdPg(ctx context.Context, args []string) (Reply, error) {
	name, label := b.cfg.Project+"-postgres-1", "Postgres"
	if len(args) > 0 && args[0] == "stg" {
		c, err := b.resolveAny(ctx, "stg-postgres")
		if err != nil {
			return Reply{}, err
		}
		name, label, args = c.Name, "Postgres staging", args[1:]
	}
	kind := ""
	if len(args) > 0 {
		kind = strings.ToLower(args[0])
	}
	q, ok := pgQueries[kind]
	if !ok {
		return Reply{}, fmt.Errorf("dùng: /pg, /pg conn, /pg locks, /pg size (thêm stg ở trước để xem staging)")
	}
	// The SQL travels as an argument ($1), never spliced into the shell text.
	out, err := b.docker.Exec(ctx, name, "sh", "-c",
		`psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "${POSTGRES_DB:-$POSTGRES_USER}" -At -F ' | ' -c "$1"`, "sh", q[2])
	if err != nil {
		return Reply{}, err
	}
	title := "🗄 <b>" + label + "</b> — " + q[0]
	if strings.TrimSpace(out) == "" {
		return Reply{HTML: title + ": không có dòng nào."}, nil
	}
	return textReply(title, q[1]+"\n"+out, "postgres"), nil
}

func (b *Bot) cmdJvm(ctx context.Context, _ []string) (Reply, error) {
	const j = `job="erg-backend"`
	var s strings.Builder
	s.WriteString("☕ <b>JVM backend</b>\n")
	fmt.Fprintf(&s, "Chạy được %s · CPU tiến trình %s · CPU máy %s\n",
		durH(time.Duration(b.val(ctx, `max(process_uptime_seconds{`+j+`})`))*time.Second),
		num(100*b.val(ctx, `max(process_cpu_usage{`+j+`})`), "%"), num(100*b.val(ctx, `max(system_cpu_usage{`+j+`})`), "%"))
	fmt.Fprintf(&s, "Heap %s / %s · ngoài heap %s · class %s\n",
		bytesH(b.val(ctx, `sum(jvm_memory_used_bytes{`+j+`,area="heap"})`)), bytesH(b.val(ctx, `sum(jvm_memory_max_bytes{`+j+`,area="heap"})`)),
		bytesH(b.val(ctx, `sum(jvm_memory_used_bytes{`+j+`,area="nonheap"})`)), num(b.val(ctx, `max(jvm_classes_loaded_classes{`+j+`})`), ""))
	fmt.Fprintf(&s, "Thread %s (đỉnh %s, daemon %s)\n", num(b.val(ctx, `max(jvm_threads_live_threads{`+j+`})`), ""),
		num(b.val(ctx, `max(jvm_threads_peak_threads{`+j+`})`), ""), num(b.val(ctx, `max(jvm_threads_daemon_threads{`+j+`})`), ""))
	if rows, err := b.prom.Query(ctx, `sum by (state) (jvm_threads_states_threads{`+j+`})`); err == nil && len(rows) > 0 {
		parts := make([]string, 0, len(rows))
		for _, r := range rows {
			if r.Value > 0 {
				parts = append(parts, fmt.Sprintf("%s %.0f", esc(r.Labels["state"]), r.Value))
			}
		}
		s.WriteString("   " + strings.Join(parts, " · ") + "\n")
	}
	fmt.Fprintf(&s, "GC 1 giờ: %s lần, tổng %s · lần dừng dài nhất %s\n",
		count(b.val(ctx, `sum(increase(jvm_gc_pause_seconds_count{`+j+`}[1h]))`)),
		ms(b.val(ctx, `sum(increase(jvm_gc_pause_seconds_sum{`+j+`}[1h]))`)), ms(b.val(ctx, `max(jvm_gc_pause_seconds_max{`+j+`})`)))
	fmt.Fprintf(&s, "Hikari: active %s · idle %s · pending %s · max %s",
		num(b.val(ctx, `sum(hikaricp_connections_active{`+j+`})`), ""), num(b.val(ctx, `sum(hikaricp_connections_idle{`+j+`})`), ""),
		num(b.val(ctx, `sum(hikaricp_connections_pending{`+j+`})`), ""), num(b.val(ctx, `sum(hikaricp_connections_max{`+j+`})`), ""))
	return Reply{HTML: s.String()}, nil
}

var idInPath = regexp.MustCompile(`[0-9a-f]{8}-[0-9a-f-]{27}|\d{3,}`)

type ranked struct {
	key string
	n   int
}

func topN(m map[string]int, n int) []ranked {
	out := make([]ranked, 0, len(m))
	for k, v := range m {
		out = append(out, ranked{k, v})
	}
	sort.Slice(out, func(i, j int) bool {
		if out[i].n != out[j].n {
			return out[i].n > out[j].n
		}
		return out[i].key < out[j].key
	})
	if len(out) > n {
		out = out[:n]
	}
	return out
}

// summarizeAccess turns nginx's JSON access lines into counts a phone screen can hold. Health probes are counted
// apart so they do not drown real users.
func summarizeAccess(raw, filter string) string {
	type row struct {
		Client, Method, URI, Status, UA string
		RequestTime                     string `json:"request_time"`
	}
	type slow struct {
		sec  float64
		line string
	}
	var total, probes int
	classes, routes, failures, clients := map[string]int{}, map[string]int{}, map[string]int{}, map[string]bool{}
	var slowest []slow
	lower := strings.ToLower(filter)
	for _, line := range strings.Split(raw, "\n") {
		i := strings.IndexByte(line, '{')
		if i < 0 || (filter != "" && !strings.Contains(strings.ToLower(line), lower)) {
			continue
		}
		var r row
		if json.Unmarshal([]byte(line[i:]), &r) != nil || r.Status == "" {
			continue
		}
		path, _, _ := strings.Cut(r.URI, "?")
		if strings.HasPrefix(r.UA, "Blackbox") || strings.HasPrefix(r.UA, "Go-http-client") || path == "/ready" || path == "/health" {
			probes++
			continue
		}
		total++
		clients[r.Client] = true
		classes[r.Status[:1]+"xx"]++
		route := r.Method + " " + clip(idInPath.ReplaceAllString(path, "{id}"), 60)
		routes[route]++
		if r.Status[0] == '4' || r.Status[0] == '5' {
			failures[r.Status+" "+route]++
		}
		if sec, err := strconv.ParseFloat(r.RequestTime, 64); err == nil {
			slowest = append(slowest, slow{sec, fmt.Sprintf("%6.0f ms  %s %s", sec*1000, r.Status, route)})
		}
	}
	var s strings.Builder
	fmt.Fprintf(&s, "%d request của người dùng · %d địa chỉ khác nhau · %d lượt dò sức khoẻ\n", total, len(clients), probes)
	for _, c := range []string{"2xx", "3xx", "4xx", "5xx"} {
		fmt.Fprintf(&s, "%s %d   ", c, classes[c])
	}
	s.WriteString("\n\n── Gọi nhiều nhất\n")
	for _, r := range topN(routes, 8) {
		fmt.Fprintf(&s, "%6d  %s\n", r.n, r.key)
	}
	if len(failures) > 0 {
		s.WriteString("\n── Lỗi 4xx/5xx\n")
		for _, r := range topN(failures, 8) {
			fmt.Fprintf(&s, "%6d  %s\n", r.n, r.key)
		}
	}
	sort.Slice(slowest, func(i, j int) bool { return slowest[i].sec > slowest[j].sec })
	if len(slowest) > 5 {
		slowest = slowest[:5]
	}
	if len(slowest) > 0 {
		s.WriteString("\n── Chậm nhất\n")
		for _, r := range slowest {
			s.WriteString(r.line + "\n")
		}
	}
	return s.String()
}

func (b *Bot) cmdAccess(ctx context.Context, args []string) (Reply, error) {
	name, label := "nginx", "production"
	if len(args) > 0 && args[0] == "stg" {
		name, label, args = "stg-nginx", "staging", args[1:]
	}
	c, err := b.resolveAny(ctx, name)
	if err != nil {
		return Reply{}, err
	}
	_, since, filter := parseLogArgs(args, 0)
	if since == "" {
		since = "15m"
	}
	raw, err := b.docker.Logs(ctx, c.Name, 20000, since)
	if err != nil {
		return Reply{}, err
	}
	title := fmt.Sprintf("🚦 <b>Truy cập %s</b> trong %s", label, esc(since))
	if filter != "" {
		title += " chứa “" + esc(filter) + "”"
	}
	return textReply(title, summarizeAccess(raw, filter), "access"), nil
}

func (b *Bot) cmdImages(ctx context.Context, _ []string) (Reply, error) {
	out, err := run(ctx, 20*time.Second, "docker", "images", "--format", "{{.Repository}}:{{.Tag}}|{{.CreatedSince}}|{{.Size}}")
	if err != nil {
		return Reply{}, fmt.Errorf("docker images: %s", firstLine(out))
	}
	running := map[string]bool{}
	if list, err := b.docker.All(ctx); err == nil {
		for _, p := range list {
			running[p.Image] = true
		}
	}
	current, rollback := "", ""
	if raw, err := os.ReadFile(b.cfg.EnvFile); err == nil {
		current, rollback = readImages(string(raw))
	}
	var rows []string
	for _, l := range strings.Split(strings.TrimSpace(out), "\n") {
		f := strings.Split(l, "|")
		if len(f) < 3 || !strings.HasPrefix(f[0], "erg") {
			continue
		}
		mark := "  "
		switch {
		case f[0] == rollback && rollback != current:
			mark = "↩ "
		case running[f[0]]:
			mark = "▶ "
		}
		rows = append(rows, fmt.Sprintf("%s%-34s %-14s %s", mark, clip(shortImage(f[0]), 34), clip(f[1], 14), f[2]))
	}
	if len(rows) > 30 {
		rows = append(rows[:30], fmt.Sprintf("… và %d image nữa", len(rows)-30))
	}
	return textReply("🧱 <b>Image ERG trên máy</b> (▶ đang chạy · ↩ bản rollback của backend)", strings.Join(rows, "\n"), "images"), nil
}

func (b *Bot) cmdAudit(_ context.Context, args []string) (Reply, error) {
	n := 20
	if len(args) > 0 && isNumber(args[0]) {
		n, _ = strconv.Atoi(args[0])
	}
	n = max(1, min(n, 200))
	// shortcut: reads the whole audit file; it grows a line per command, rotate it if it ever gets large.
	raw, err := os.ReadFile(b.cfg.AuditLog)
	if err != nil {
		return Reply{}, fmt.Errorf("không đọc được nhật ký bot")
	}
	lines := strings.Split(strings.TrimSpace(string(raw)), "\n")
	if len(lines) > n {
		lines = lines[len(lines)-n:]
	}
	var rows []string
	for _, l := range lines {
		var e struct {
			At      time.Time `json:"at"`
			User    int64     `json:"user"`
			Command string    `json:"command"`
			Result  string    `json:"result"`
		}
		if json.Unmarshal([]byte(l), &e) != nil {
			continue
		}
		rows = append(rows, fmt.Sprintf("%s  %d  %s → %s", e.At.In(b.cfg.Location).Format("02/01 15:04"), e.User, clip(e.Command, 60), clip(e.Result, 60)))
	}
	return textReply(fmt.Sprintf("🧾 <b>Nhật ký bot</b> — %d dòng cuối", len(rows)), strings.Join(rows, "\n"), "audit"), nil
}
