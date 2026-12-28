package main

import (
	"context"
	"crypto/rand"
	"encoding/hex"
	"fmt"
	"log"
	"net/http"
	"regexp"
	"strings"
	"sync"
	"time"
)

// Reply is what a command sends back: HTML text and, for long output, a file.
type Reply struct {
	HTML    string
	Doc     []byte
	DocName string
}

// Action is a state-changing command waiting for confirmation (button, or TOTP code when configured).
type Action struct {
	ID      string
	Label   string
	Run     func(ctx context.Context) (string, error)
	Expires time.Time
	Chat    int64
}

type Bot struct {
	cfg    Config
	tg     *TG
	docker Docker
	prom   Prom
	httpc  *http.Client
	totp   *TOTP
	audit  *Audit
	out    *outbox
	zalo   *Zalo   // nil when Zalo is not configured
	zout   *outbox // nil when there is no Zalo chat to notify
	gh     *GH     // nil when there is no GitHub token
	groups *zaloGroups
	bugs   *bugLog

	mu      sync.Mutex
	pending map[int64]*Action
	acting  sync.Mutex // one state change at a time

	readers map[string]func(context.Context, []string) (Reply, error)
	actions map[string]func(context.Context, []string) (*Action, error)
}

var commandHelp = [][2]string{
	{"status", "Tổng quan server: CPU, RAM, disk, backend, DB, backup, alert"},
	{"services", "Trạng thái, CPU, RAM của từng service"},
	{"ps", "Mọi container trên máy, kể cả staging và frontend"},
	{"service", "Chi tiết một service: /service backend"},
	{"inside", "Nhìn vào trong container: /inside backend"},
	{"procs", "Tiến trình trong container: /procs fe"},
	{"ls", "Liệt kê thư mục trong container: /ls backend /app"},
	{"cat", "Đọc file trong container: /cat nginx /etc/nginx/nginx.conf"},
	{"env", "Biến môi trường của container (đã che giá trị nhạy cảm)"},
	{"logs", "Log một service: /logs backend 300 30m từ_khoá"},
	{"errors", "Chỉ dòng lỗi: /errors backend 1h"},
	{"top", "API gọi nhiều, chậm, lỗi nhiều nhất: /top 1h"},
	{"access", "Ai đang gọi gì: /access 15m (thêm stg để xem staging)"},
	{"db", "Postgres, connection pool, Redis, cache"},
	{"pg", "Truy vấn đang chạy: /pg, /pg conn, /pg locks, /pg size"},
	{"jvm", "Heap, thread, GC của backend"},
	{"check", "Thử các địa chỉ vào hệ thống qua IPv4 và IPv6"},
	{"tunnel", "Tình trạng Cloudflare Tunnel"},
	{"host", "Máy chủ: tải, RAM, tiến trình ngốn CPU"},
	{"journal", "Log dịch vụ máy chủ: /journal cloudflared 200 2h"},
	{"logins", "Đăng nhập SSH gần đây và số lần thử sai"},
	{"images", "Image ERG trên máy, bản đang chạy và bản rollback"},
	{"audit", "Ai đã ra lệnh gì cho bot: /audit 30"},
	{"alerts", "Alert đang kêu"},
	{"backups", "Danh sách và tình trạng backup"},
	{"disk", "Dung lượng ổ đĩa và Docker"},
	{"report", "Báo cáo tổng hợp 24 giờ"},
	{"testalert", "Bắn một alert thử qua Alertmanager để kiểm đường báo"},
	{"backup", "⚠️ Chạy backup DB ngay"},
	{"restart", "⚠️ Restart một service: /restart backend"},
	{"rollback", "⚠️ Đưa backend về image trước"},
	{"prune", "⚠️ Dọn image và build cache cũ"},
	{"assign", "Giao issue cho dev, đưa lên Project: /assign 12 an [Doing]"},
	{"newtask", "Tạo issue mới và giao: /newtask an [BUG][LMS] Tiêu đề"},
	{"setstatus", "Đổi Status trên Project: /setstatus 12 Done"},
	{"tasks", "Việc đang mở của một dev: /tasks an"},
	{"register", "Chọn loại tin cho nhóm Zalo đang gõ lệnh: /register lms"},
	{"cancel", "Huỷ thao tác đang chờ xác nhận"},
	{"issue", "Issue hôm nay và trong tháng còn tồn, kèm trạng thái. /issue open: mọi issue còn tồn, /issue teacher: chỉ lỗi giáo viên báo"},
	{"help", "Danh sách lệnh"},
}

// commandName takes the Vietnamese names commands had until 28/12/2026, so whoever learned them is not stopped.
func commandName(name string) string {
	old := map[string]string{"dangky": "register", "giao": "assign", "taoviec": "newtask", "trangthai": "setstatus", "viec": "tasks", "issues": "issue"}
	if now, ok := old[name]; ok {
		return now
	}
	return name
}

func NewBot(cfg Config) *Bot {
	httpc := &http.Client{Timeout: 15 * time.Second}
	b := &Bot{
		cfg: cfg, tg: NewTG(cfg.Token), docker: Docker{cfg.Project},
		prom: Prom{cfg.PromURL, httpc}, httpc: httpc, totp: NewTOTP(cfg.TOTPSecret),
		audit: &Audit{path: cfg.AuditLog}, groups: &zaloGroups{path: cfg.ZaloGroups}, bugs: &bugLog{path: cfg.BugLog}, out: newOutbox(), pending: map[int64]*Action{},
	}
	b.readers = map[string]func(context.Context, []string) (Reply, error){
		"status": b.cmdStatus, "services": b.cmdServices, "service": b.cmdService, "logs": b.cmdLogs,
		"errors": b.cmdErrors, "top": b.cmdTop, "db": b.cmdDB, "alerts": b.cmdAlerts,
		"backups": b.cmdBackups, "disk": b.cmdDisk, "report": b.cmdReport, "help": b.cmdHelp, "start": b.cmdHelp,
		"testalert": b.cmdTestAlert,
		"ps":        b.cmdPs, "inside": b.cmdInside, "procs": b.cmdProcs, "ls": b.cmdLs, "cat": b.cmdCat, "env": b.cmdEnv,
		"access": b.cmdAccess, "pg": b.cmdPg, "jvm": b.cmdJvm, "check": b.cmdCheck, "tunnel": b.cmdTunnel,
		"host": b.cmdHost, "journal": b.cmdJournal, "logins": b.cmdLogins, "images": b.cmdImages, "audit": b.cmdAudit,
		"assign": b.cmdAssign, "newtask": b.cmdNewTask, "setstatus": b.cmdStatusSet, "tasks": b.cmdTasks,
		"issue": b.cmdIssues,
	}
	b.actions = map[string]func(context.Context, []string) (*Action, error){
		"restart": b.actRestart, "backup": b.actBackup, "rollback": b.actRollback, "prune": b.actPrune,
	}
	if cfg.ZaloToken != "" {
		b.zalo = NewZalo(cfg.ZaloToken, cfg.ZaloAPI)
		if cfg.ZaloChatID != "" {
			b.zout = newOutbox()
		}
	}
	if cfg.GitHubToken != "" {
		b.gh = NewGH(cfg)
	}
	return b
}

func (b *Bot) Run(ctx context.Context) {
	if err := b.tg.SetCommands(ctx, commandHelp); err != nil {
		log.Printf("setMyCommands: %v", err)
	}
	// Read the last-alive stamp before alive() overwrites it.
	b.notify(ctx, "HỆ THỐNG", bootMessage(time.Now(), lastAlive(b.cfg.AliveFile), hostUptime(), b.cfg.Location))
	go b.sendLoop(ctx, b.out, "Telegram", func(html string) error { return b.tg.Send(ctx, b.cfg.NotifyChatID, html, nil) })
	if b.zout != nil {
		go b.sendLoop(ctx, b.zout, "Zalo", func(html string) error { return b.sendServerNotice(ctx, html) })
		go b.watchAlerts(ctx)
	}
	if b.zalo != nil {
		go b.zaloLoop(ctx)
		go b.watchTeacherNotices(ctx)
	}
	if b.cfg.GitHubListen != "" && b.cfg.GitHubSecret != "" {
		go b.serveGitHub(ctx)
	}
	go b.alive(ctx)
	go b.watchdog(ctx)
	go b.dailyReport(ctx)
	var offset int64
	for ctx.Err() == nil {
		updates, err := b.tg.Updates(ctx, offset)
		if err != nil {
			log.Printf("getUpdates: %v", err)
			sleep(ctx, 5*time.Second)
			continue
		}
		for _, u := range updates {
			offset = u.UpdateID + 1
			log.Printf("update %d (message=%t callback=%t)", u.UpdateID, u.Message != nil, u.CallbackQuery != nil)
			go b.handle(ctx, u)
		}
	}
}

func (b *Bot) handle(ctx context.Context, u Update) {
	defer func() {
		if r := recover(); r != nil {
			log.Printf("panic handling update %d: %v", u.UpdateID, r)
		}
	}()
	if cb := u.CallbackQuery; cb != nil {
		b.handleCallback(ctx, cb)
		return
	}
	m := u.Message
	if m == nil || m.From == nil {
		return
	}
	if !b.cfg.AllowedIDs[m.From.ID] {
		b.audit.Record(m.From.ID, clip(m.Text, 80), "denied")
		return // say nothing: an unknown user learns nothing about the server
	}
	text := strings.TrimSpace(m.Text)
	if sixDigits.MatchString(text) {
		b.confirmWithCode(ctx, m.From.ID, m.Chat.ID, text)
		return
	}
	if !strings.HasPrefix(text, "/") {
		_ = b.tg.Send(ctx, m.Chat.ID, "Gõ /help để xem lệnh.", nil)
		return
	}
	fields := strings.Fields(text)
	name := strings.ToLower(strings.TrimPrefix(strings.SplitN(fields[0], "@", 2)[0], "/"))
	name = commandName(name)
	args := fields[1:]
	b.audit.Record(m.From.ID, clip(text, 200), "received")

	if name == "cancel" {
		b.mu.Lock()
		_, had := b.pending[m.From.ID]
		delete(b.pending, m.From.ID)
		b.mu.Unlock()
		_ = b.tg.Send(ctx, m.Chat.ID, map[bool]string{true: "Đã huỷ thao tác đang chờ.", false: "Không có thao tác nào đang chờ."}[had], nil)
		return
	}
	if read, ok := b.readers[name]; ok {
		cctx, cancel := context.WithTimeout(ctx, 2*time.Minute)
		defer cancel()
		reply, err := read(cctx, args)
		b.deliver(ctx, m.Chat.ID, reply, err)
		return
	}
	if act, ok := b.actions[name]; ok {
		a, err := act(ctx, args)
		if err != nil {
			_ = b.tg.Send(ctx, m.Chat.ID, "❌ "+esc(err.Error()), nil)
			return
		}
		b.ask(ctx, m.From.ID, m.Chat.ID, a)
		return
	}
	_ = b.tg.Send(ctx, m.Chat.ID, "Không có lệnh /"+esc(name)+". Gõ /help.", nil)
}

var sixDigits = regexp.MustCompile(`^\d{6}$`)

func (b *Bot) deliver(ctx context.Context, chat int64, r Reply, err error) {
	if err != nil {
		_ = b.tg.Send(ctx, chat, "❌ "+esc(err.Error()), nil)
		return
	}
	if r.Doc != nil {
		if e := b.tg.SendDocument(ctx, chat, r.DocName, r.Doc, clip(r.HTML, 900)); e != nil {
			_ = b.tg.Send(ctx, chat, "❌ gửi file lỗi: "+esc(e.Error()), nil)
		}
		return
	}
	if e := b.tg.Send(ctx, chat, r.HTML, nil); e != nil {
		log.Printf("send: %v", e)
	}
}

func newID() string {
	var raw [6]byte
	_, _ = rand.Read(raw[:])
	return hex.EncodeToString(raw[:])
}

func (b *Bot) ask(ctx context.Context, user, chat int64, a *Action) {
	a.ID, a.Chat, a.Expires = newID(), chat, time.Now().Add(2*time.Minute)
	b.mu.Lock()
	b.pending[user] = a
	b.mu.Unlock()
	if b.totp != nil {
		_ = b.tg.Send(ctx, chat, "⚠️ <b>"+esc(a.Label)+"</b>\nGửi mã 6 số từ app Authenticator trong 2 phút để thực hiện.",
			[][]Button{{{Text: "❌ Huỷ", Data: "no:" + a.ID}}})
		return
	}
	_ = b.tg.Send(ctx, chat, "⚠️ <b>"+esc(a.Label)+"</b>\nXác nhận trong 2 phút?",
		[][]Button{{{Text: "✅ Thực hiện", Data: "ok:" + a.ID}, {Text: "❌ Huỷ", Data: "no:" + a.ID}}})
}

func (b *Bot) take(user int64, id string) *Action {
	b.mu.Lock()
	defer b.mu.Unlock()
	a := b.pending[user]
	if a == nil || (id != "" && a.ID != id) {
		return nil
	}
	delete(b.pending, user)
	if time.Now().After(a.Expires) {
		return nil
	}
	return a
}

func (b *Bot) handleCallback(ctx context.Context, cb *Callback) {
	if !b.cfg.AllowedIDs[cb.From.ID] {
		b.audit.Record(cb.From.ID, "callback "+cb.Data, "denied")
		b.tg.AnswerCallback(ctx, cb.ID, "")
		return
	}
	verb, id, _ := strings.Cut(cb.Data, ":")
	if verb == "no" {
		b.take(cb.From.ID, id)
		b.tg.AnswerCallback(ctx, cb.ID, "Đã huỷ")
		if cb.Message != nil {
			b.tg.EditText(ctx, cb.Message.Chat.ID, cb.Message.MessageID, "❌ Đã huỷ.")
		}
		return
	}
	if verb != "ok" || b.totp != nil {
		b.tg.AnswerCallback(ctx, cb.ID, "Cần mã TOTP")
		return
	}
	a := b.take(cb.From.ID, id)
	b.tg.AnswerCallback(ctx, cb.ID, "")
	if a == nil {
		_ = b.tg.Send(ctx, cb.Message.Chat.ID, "Thao tác đã hết hạn hoặc đã chạy. Gõ lại lệnh.", nil)
		return
	}
	if cb.Message != nil {
		b.tg.EditText(ctx, cb.Message.Chat.ID, cb.Message.MessageID, "⏳ "+esc(a.Label)+"…")
	}
	b.execute(ctx, cb.From.ID, a)
}

func (b *Bot) confirmWithCode(ctx context.Context, user, chat int64, code string) {
	if b.totp == nil {
		_ = b.tg.Send(ctx, chat, "Bot chưa bật TOTP: bấm nút ✅ dưới thao tác.", nil)
		return
	}
	b.mu.Lock()
	a := b.pending[user]
	b.mu.Unlock()
	if a == nil {
		_ = b.tg.Send(ctx, chat, "Không có thao tác nào đang chờ mã.", nil)
		return
	}
	if err := b.totp.Verify(code, time.Now()); err != nil {
		b.audit.Record(user, "totp "+a.Label, "rejected: "+err.Error())
		_ = b.tg.Send(ctx, chat, "❌ "+esc(err.Error()), nil)
		return
	}
	if a = b.take(user, a.ID); a == nil {
		_ = b.tg.Send(ctx, chat, "Thao tác đã hết hạn. Gõ lại lệnh.", nil)
		return
	}
	b.execute(ctx, user, a)
}

func (b *Bot) execute(ctx context.Context, user int64, a *Action) {
	b.runAction(ctx, user, a, func(html string) { _ = b.tg.Send(ctx, a.Chat, html, nil) })
}

// runAction runs a confirmed action and reports through say, so Telegram and Zalo share it.
func (b *Bot) runAction(ctx context.Context, user int64, a *Action, say func(html string)) {
	if !b.acting.TryLock() {
		say("⏳ Đang có thao tác khác chạy, thử lại sau.")
		return
	}
	defer b.acting.Unlock()
	say("⏳ Đang chạy: " + esc(a.Label) + "…")
	cctx, cancel := context.WithTimeout(ctx, 10*time.Minute)
	defer cancel()
	started := time.Now()
	out, err := a.Run(cctx)
	took := durH(time.Since(started))
	if err != nil {
		b.audit.Record(user, a.Label, "failed: "+clip(err.Error(), 300))
		say(fmt.Sprintf("❌ <b>%s</b> lỗi sau %s\n%s", esc(a.Label), took, pre(Redact(err.Error()+"\n"+out))))
		return
	}
	b.audit.Record(user, a.Label, "ok")
	say(fmt.Sprintf("✅ <b>%s</b> xong sau %s\n%s", esc(a.Label), took, out))
}

func sleep(ctx context.Context, d time.Duration) {
	select {
	case <-ctx.Done():
	case <-time.After(d):
	}
}
