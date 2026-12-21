# Bot Zalo báo issue GitHub Project — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Bot vận hành `erg-ops-bot` (Go) gửi vào **nhóm Zalo** khi một issue trong GitHub Project của org được giao người hoặc đổi cột Status. Tuỳ chọn gửi kèm cảnh báo vận hành sang Zalo.

**Architecture:** Không viết bot mới và không đụng Spring BE. Thêm vào binary Go đang chạy trên production (`ops/bot`, systemd `erg-ops-bot`):
(1) Kênh gửi Zalo dùng cùng cơ chế outbox/sendLoop như Telegram.
(2) HTTP listener `127.0.0.1:8790` nhận webhook cấp org của GitHub. Cloudflare Tunnel đưa `https://bot.erg.edu.vn/github` vào listener này.
(3) GraphQL GitHub để lấy số, tên và người được giao của issue, vì payload `projects_v2_item` không có các thông tin đó.
Telegram vẫn giữ các lệnh tương tác (`/restart`, `/rollback` dùng nút xác nhận + TOTP, gửi file log). Zalo Bot API chưa có tài liệu nào xác nhận inline keyboard hay `sendDocument` (chỉ thấy `sendMessage/sendPhoto/sendSticker/sendChatAction`). Ngoài ra Alertmanager, `deploy.sh` và `uptime.yml` đều gửi thẳng tới Telegram.

**Tech Stack:** Go 1.24, chỉ thư viện chuẩn (`net/http`, `crypto/hmac`, `encoding/json`, `html`), giống code bot hiện tại. Zalo Bot Platform (`bot-api.zaloplatforms.com`). GitHub org webhook + GraphQL API v4.

**Spec:** Không có file spec riêng. Yêu cầu lấy từ hội thoại ngày 21/12/2026: "Bot có thể hoạt động trong nhóm á, và nhớ là dùng issue từ github project"; "nếu viết BOT được bằng go hoặc rust mà zalo có hỗ trợ thì làm bằng cái đó nhé, thay thế hoặc tối ưu lại con Bot telegram".

## Global Constraints

- Chỉ dùng thư viện chuẩn Go; không thêm dependency vào `ops/bot/go.mod`.
- Code phải qua `gofmt -l .` (rỗng) và `go test ./...`. CI đã chạy cả hai ở `.github/workflows/ci.yml:310-315`.
- Không bao giờ ghi token Zalo, token GitHub, webhook secret hay URL chứa token vào log hoặc lỗi trả về. Lỗi HTTP chỉ ghi tên method, theo cách `telegram.go:75` đang làm.
- Mọi tin hiển thị bằng tiếng Việt. Giờ hiển thị theo `cfg.Location` (Asia/Ho_Chi_Minh), dạng `15:04 02/01`.
- Tin Zalo là văn bản thuần, tối đa 2000 ký tự mỗi tin (giới hạn của Zalo API). Tin dài hơn thì chia theo dòng.
- Listener chỉ bind `127.0.0.1`, không bao giờ `0.0.0.0`.
- Thiếu cấu hình một phần (có secret nhưng không có chat_id, ...) thì `LoadConfig` trả lỗi; thiếu hẳn thì tính năng tắt im lặng. Bot Telegram vẫn chạy như cũ khi không bật Zalo.
- Đưa lên main qua PR, không push thẳng. Deploy lên production phải hỏi chủ dự án trước.
- Mọi thay đổi trên server được ghi vào `ops/bot/README.md`: tên biến, nơi lấy giá trị, các bước dựng lại. Không ghi giá trị bí mật.

## Review Focus

1. **GitHub gửi lại cùng một delivery** (bấm "Redeliver", hoặc sự kiện đến 2 lần): nhóm chỉ nhận 1 tin. → test `TestHookIgnoresRepeatedDelivery` (Task 3).
2. **Đóng issue khiến built-in workflow của Project tự kéo sang Done**: chỉ báo 1 tin "Status → Done", không báo thêm "đã đóng". Vì vậy không nghe `issues.closed/reopened`. → test `TestParseIgnoresIssueClosed` (Task 2).
3. **Issue được giao người nhưng không nằm trong Project đã cấu hình** (repo khác của org): không báo. → test `TestAssignedOutsideProjectIsSkipped` (Task 4).
4. **Zalo hoặc GitHub GraphQL tạm không trả lời**: tin được giữ trong outbox và gửi sau, đúng thứ tự, có ghi "Gửi trễ". GraphQL lỗi thì vẫn gửi tin rút gọn (chỉ có node id, kèm link project), không im lặng mất tin. → test `TestZaloSendTransientOn5xx` (Task 1), `TestRelayFallsBackWhenLookupFails` (Task 4).
5. **Tiêu đề issue chứa `<`, `&`, hoặc dài 300 ký tự**: Zalo hiện đúng ký tự (không còn `&lt;`), Telegram không lỗi HTML. → test `TestHTMLToTextUnescapes`, `TestFormatEscapesTitle` (Task 1, Task 2).

---

## File Structure (tất cả trong `ops/bot/`)

| File | Trách nhiệm |
|---|---|
| `zalo.go` (mới) | Client Zalo: `Send`, `RawUpdates`; `htmlToText`; chia tin 2000 ký tự |
| `github_events.go` (mới) | Parse payload webhook thành `ghJob`, format tin HTML. Không làm I/O |
| `github_api.go` (mới) | GraphQL: lấy thông tin issue theo node id |
| `github_hook.go` (mới) | HTTP handler: kiểm HMAC, giới hạn body, chống trùng, đẩy vào hàng đợi; worker relay |
| `config.go` (sửa) | Biến `BOT_ZALO_*`, `BOT_GITHUB_*` |
| `notify.go` (sửa) | `sendLoop` nhận outbox + hàm gửi; `notify` gửi thêm sang Zalo khi bật |
| `bot.go` (sửa) | `Bot` có `zalo`, `zout`, `gh`; `Run` khởi động loop Zalo + listener |
| `main.go` (sửa) | Lệnh phụ `erg-ops-bot zalo-chats`: in update thô để lấy chat_id nhóm |
| `README.md` (sửa) | Mục "Zalo + GitHub Project": cài đặt, biến, dựng lại |
| `*_test.go` | Test cho từng file mới |

---

### Task 1: Client Zalo + chuyển HTML → văn bản

**Files:**
- Create: `ops/bot/zalo.go`
- Test: `ops/bot/zalo_test.go`

**Interfaces:**
- Consumes: `errTransient` (`telegram.go:16`), `bytesLines` (`telegram.go:202`).
- Produces:
  - `type Zalo struct { base string; http *http.Client }`
  - `func NewZalo(token, apiURL string) *Zalo`, với `base = apiURL + "/bot" + token`
  - `func (z *Zalo) Send(ctx context.Context, chatID, html string) error`: chuyển `htmlToText`, chia ≤2000 rune, `POST {base}/sendMessage` với `{"chat_id","text"}`
  - `func (z *Zalo) RawUpdates(ctx context.Context) (json.RawMessage, error)`: `POST {base}/getUpdates` `{"timeout":30}`, trả `result` thô
  - `func htmlToText(s string) string`: bỏ thẻ `<...>`, rồi `html.UnescapeString`
  - `func splitText(s string, limit int) []string`: cắt theo dòng, đếm theo rune

- [ ] **Step 1: Write the failing tests**

```go
func TestHTMLToTextUnescapes(t *testing.T) {
	got := htmlToText("<b>#12</b> a &lt;b&gt; &amp; c\n<i>x</i>")
	if got != "#12 a <b> & c\nx" { t.Fatalf("%q", got) }
}
func TestSplitTextCountsRunes(t *testing.T) {
	s := strings.Repeat("ệ", 1500) + "\n" + strings.Repeat("ệ", 1500)
	parts := splitText(s, 2000)
	if len(parts) != 2 { t.Fatalf("parts=%d", len(parts)) }
	for _, p := range parts { if utf8.RuneCountInString(p) > 2000 { t.Fatal("over limit") } }
}
func TestZaloSendPostsPlainText(t *testing.T) // httptest server: path "/botTOK/sendMessage", body chat_id=="g1", text=="#1 a<b", reply {"ok":true}
func TestZaloSendTransientOn5xx(t *testing.T) // server 502 → errors.Is(err, errTransient); err.Error() không chứa "TOK"
func TestZaloSendRefusedIsPermanent(t *testing.T) // 200 {"ok":false,"description":"bad chat"} → err != nil && !errors.Is(err, errTransient)
```

- [ ] **Step 2: Run to verify they fail**

Run (trong `ops/bot`): `go test -run 'HTMLToText|SplitText|ZaloSend' ./...`
Expected: FAIL, `undefined: htmlToText`

- [ ] **Step 3: Implement `zalo.go`**

Xử lý response theo `TG.do` (`telegram.go:71-96`): lỗi mạng, 429 hoặc ≥500 bọc `errTransient`; `ok:false` thì trả lỗi thường kèm `description`. HTTP client timeout 40s. Một dòng dài hơn giới hạn thì cắt cứng ở rune thứ `limit-1` rồi thêm "…".

- [ ] **Step 4: Run tests, expect PASS**; `gofmt -l .` rỗng.

- [ ] **Step 5: Commit** `feat(bot): Zalo sender for the ops bot`

---

### Task 2: Parse và format sự kiện GitHub (thuần, không I/O)

**Files:**
- Create: `ops/bot/github_events.go`
- Test: `ops/bot/github_events_test.go`

**Interfaces:**
- Produces:
  - `type ghJob struct { Kind string /* "assigned" | "unassigned" | "status" */; NodeID string /* issue/PR/draft node id */; Actor, Assignee, From, To string; ProjectNumber int; Number int; Title, URL, Repo string }`. Các trường Number/Title/URL/Repo có sẵn cho sự kiện `issues`; với `status` thì Task 4 điền sau.
  - `func parseEvent(event string, body []byte, statusField string, project int) (ghJob, bool, error)`: `bool=false` nghĩa là bỏ qua có chủ đích; `error` nghĩa là JSON hỏng.
  - `func formatJob(j ghJob, projectURL string) string`: trả HTML.

Quy tắc parse:
- `issues` + action `assigned`/`unassigned`: lấy `issue.node_id`, `issue.number`, `issue.title`, `issue.html_url`, `repository.full_name`, `assignee.login`, `sender.login`. Mọi action khác của `issues` thì bỏ qua.
- `projects_v2_item` + action `edited`, `changes.field_value.field_name == statusField`, và (`project == 0` hoặc `changes.field_value.project_number == project`): `NodeID = projects_v2_item.content_node_id`, `From/To = changes.field_value.from.name / to.name` (nil thì để chuỗi rỗng), `Actor = sender.login`. Các trường hợp khác thì bỏ qua.
- Mọi event khác (kể cả `ping`): bỏ qua.

Mẫu tin (exact copy; `T` là tiêu đề đã qua `html.EscapeString` và cắt còn 200 rune):
- assigned: `📌 <b>#{Number} {T}</b>\nGiao cho @{Assignee} (bởi @{Actor})\n{Repo} · {URL}`
- unassigned: `➖ <b>#{Number} {T}</b>\nBỏ giao @{Assignee} (bởi @{Actor})\n{Repo} · {URL}`
- status, To == "Done" (so không phân biệt hoa thường): `✅ <b>#{Number} {T}</b>\nTrạng thái: {From} → {To} (bởi @{Actor})\n{Repo} · {URL}`
- status, trường hợp khác: giống trên nhưng mở đầu bằng `🔄`. From rỗng thì viết `(trống)`.
- Number == 0 (chưa tra được): dòng đầu là `<b>Một mục trong Project</b>`, dòng cuối là `{projectURL}`.

- [ ] **Step 1: Write the failing tests**. Mỗi fixture là một payload JSON thu gọn viết inline trong test.

```go
func TestParseAssigned(t *testing.T)        // → Kind "assigned", Number 131, Assignee "an", Actor "binh", Repo "eduriseglobalvn/erg-system"
func TestParseIgnoresIssueClosed(t *testing.T) // issues/closed → ok == false
func TestParseStatusChange(t *testing.T)    // projects_v2_item edited, field_name "Status", project_number 3, project=3 → Kind "status", From "Todo", To "In Progress", NodeID "I_kw1"
func TestParseOtherFieldOrProjectIgnored(t *testing.T) // field_name "Priority" → false; project_number 4 với project=3 → false
func TestParseBadJSON(t *testing.T)         // err != nil
func TestFormatEscapesTitle(t *testing.T)   // Title "a<b>&" → chứa "a&lt;b&gt;&amp;"; Title 300 rune → dòng đầu ≤ 200 rune của tiêu đề + "…"
func TestFormatDoneUsesCheck(t *testing.T)  // To "done" → bắt đầu bằng "✅"; To "Review" → "🔄"; From "" → chứa "(trống) → Review"
```

- [ ] **Step 2: Run** `go test -run 'Parse|Format' ./...`. Expected: FAIL, undefined.
- [ ] **Step 3: Implement `github_events.go`**: chỉ khai báo struct cho những trường cần đọc, `json.Unmarshal` vào đó.
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** `feat(bot): turn GitHub issue and project events into messages`

---

### Task 3: Config + HTTP handler webhook

**Files:**
- Modify: `ops/bot/config.go`: thêm trường vào `Config` và đọc trong `LoadConfig`
- Create: `ops/bot/github_hook.go`
- Test: `ops/bot/github_hook_test.go`, thêm case vào `ops/bot/bot_test.go` nếu bot đang test `LoadConfig` ở đó (nếu không thì tạo `config_test.go`)

**Interfaces:**
- Consumes: `parseEvent` (Task 2).
- Produces (Config):
  - `ZaloToken string` ← `BOT_ZALO_TOKEN`; `ZaloChatID string` ← `BOT_ZALO_CHAT_ID`; `ZaloAPIURL string` ← `BOT_ZALO_API_URL`, mặc định `https://bot-api.zaloplatforms.com`; `ZaloAlerts bool` ← `BOT_ZALO_ALERTS == "on"`
  - `GitHubListen string` ← `BOT_GITHUB_LISTEN`, mặc định `127.0.0.1:8790`, giá trị `off` thì tắt; `GitHubSecret string` ← `BOT_GITHUB_WEBHOOK_SECRET`; `GitHubToken string` ← `BOT_GITHUB_TOKEN`; `GitHubProject int` ← `BOT_GITHUB_PROJECT_NUMBER` (mặc định 0 = mọi project); `GitHubProjectURL string` ← `BOT_GITHUB_PROJECT_URL`; `GitHubStatusField string` ← `BOT_GITHUB_STATUS_FIELD`, mặc định `Status`; `GitHubAPIURL string` ← `BOT_GITHUB_API_URL`, mặc định `https://api.github.com/graphql`
  - Validation: `ZaloToken` và `ZaloChatID` phải cùng có hoặc cùng trống. Có `GitHubSecret` thì bắt buộc có Zalo và `GitHubToken`. `GitHubListen` phải bắt đầu bằng `127.0.0.1:` hoặc `localhost:`.
  - `func (c Config) GitHubEnabled() bool { return c.GitHubSecret != "" && c.GitHubListen != "" }`
- Produces (hook):
  - `type ghHook struct { secret []byte; statusField string; project int; jobs chan ghJob; seen *recentSet }`
  - `func (h *ghHook) ServeHTTP(w http.ResponseWriter, r *http.Request)`
  - `func validSignature(secret, body []byte, header string) bool`: `sha256=` + hex HMAC, so sánh bằng `hmac.Equal`
  - `type recentSet` (nhớ 512 delivery id gần nhất, có mutex), `func (s *recentSet) add(id string) bool` trả false nếu đã có

Hành vi `ServeHTTP` theo thứ tự:
1. Không phải `POST /github` → 404.
2. Đọc body qua `http.MaxBytesReader` 1 MiB; vượt quá → 413.
3. Chữ ký sai hoặc thiếu → 401, log `github hook: bad signature` (không log body).
4. `X-GitHub-Event: ping` → 200.
5. `X-GitHub-Delivery` đã có trong `seen` → 200 (không xử lý lại).
6. `parseEvent` lỗi → 400. Bỏ qua → 202.
7. Đẩy vào `jobs` không chặn; kênh đầy (cap 100) → 503, để GitHub ghi nhận delivery thất bại và có thể redeliver. Xong → 202.

- [ ] **Step 1: Write the failing tests**

```go
func TestLoadConfigZaloPartialFails(t *testing.T)   // BOT_ZALO_TOKEN set, BOT_ZALO_CHAT_ID trống → error chứa "BOT_ZALO_CHAT_ID"
func TestLoadConfigGitHubNeedsZaloAndToken(t *testing.T) // có secret nhưng không có token → error
func TestLoadConfigRejectsPublicListen(t *testing.T) // "0.0.0.0:8790" → error
func TestHookRejectsBadSignature(t *testing.T)      // 401, jobs rỗng
func TestHookAcceptsAssigned(t *testing.T)          // chữ ký đúng + payload assigned → 202, nhận 1 job Kind "assigned"
func TestHookIgnoresRepeatedDelivery(t *testing.T)  // cùng X-GitHub-Delivery gửi 2 lần → đúng 1 job
func TestHookPing(t *testing.T)                     // 200, không có job
func TestHookBodyTooLarge(t *testing.T)             // body 1 MiB + 1 → 413
func TestHookQueueFull(t *testing.T)                // jobs cap 1 đã đầy → 503
```

Dùng `t.Setenv` cho config (giữ `BOT_TELEGRAM_TOKEN`, `BOT_ALLOWED_USER_IDS` hợp lệ), và `httptest.NewRecorder` cho hook.

- [ ] **Step 2: Run** `go test -run 'LoadConfig|Hook' ./...`. Expected: FAIL.
- [ ] **Step 3: Implement** phần config và `github_hook.go`.
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** `feat(bot): verified GitHub webhook endpoint`

---

### Task 4: GraphQL lookup + worker relay

**Files:**
- Create: `ops/bot/github_api.go`
- Modify: `ops/bot/github_hook.go` (thêm worker)
- Test: `ops/bot/github_api_test.go`

**Interfaces:**
- Consumes: `ghJob`, `formatJob` (Task 2); `ghHook.jobs` (Task 3).
- Produces:
  - `type ghItem struct { Number int; Title, URL, Repo string; Projects []int }`
  - `type GitHubAPI struct { url, token string; http *http.Client }`; `func NewGitHubAPI(url, token string) *GitHubAPI`
  - `func (g *GitHubAPI) Item(ctx context.Context, nodeID string) (ghItem, error)`: một query `node(id:$id){ ... on Issue {number title url repository{nameWithOwner} projectItems(first:20){nodes{project{number}}}} ... on PullRequest {cùng các trường} ... on DraftIssue {title} }`. Header `Authorization: Bearer <token>`. Response có `errors` thì trả lỗi; lỗi không chứa token.
  - `func relay(ctx context.Context, jobs <-chan ghJob, lookup func(context.Context, string) (ghItem, error), project int, projectURL string, emit func(html string))`

Quy tắc `relay` cho mỗi job:
- `status`: gọi lookup. Thành công thì điền Number/Title/URL/Repo. Lỗi thì log `github lookup failed` rồi vẫn `emit(formatJob(j, projectURL))` với Number=0.
- `assigned`/`unassigned`: khi `project != 0`, gọi lookup. Lookup thành công mà `Projects` không chứa `project` thì bỏ qua. Lookup lỗi thì vẫn gửi (tin thừa còn hơn mất tin).
- Timeout mỗi lookup là 10s.

- [ ] **Step 1: Write the failing tests**

```go
func TestItemParsesIssue(t *testing.T)             // httptest GraphQL → Number 131, Repo "eduriseglobalvn/erg-system", Projects [3]; header Authorization == "Bearer T"
func TestItemGraphQLErrorHidesToken(t *testing.T)  // {"errors":[{"message":"x"}]} → err, !strings.Contains(err.Error(), "T0KEN")
func TestRelayFillsStatusJob(t *testing.T)         // lookup giả trả item → emit nhận chuỗi chứa "#131" và "Todo → Done"
func TestRelayFallsBackWhenLookupFails(t *testing.T) // lookup lỗi → emit chứa "Một mục trong Project"
func TestAssignedOutsideProjectIsSkipped(t *testing.T) // Projects [5], project 3 → không emit
```

- [ ] **Step 2: Run** `go test -run 'Item|Relay|Assigned' ./...`. Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** `feat(bot): look up project items and relay them`

---

### Task 5: Nối vào Bot + lệnh lấy chat_id + tài liệu

**Files:**
- Modify: `ops/bot/notify.go:91-113`: `sendLoop` đổi chữ ký
- Modify: `ops/bot/bot.go:32-48, 87-118`
- Modify: `ops/bot/main.go:24`
- Modify: `ops/bot/README.md`
- Test: `ops/bot/notify_test.go` (thêm case)

**Interfaces:**
- Consumes: mọi thứ ở Task 1–4.
- Produces:
  - `func (b *Bot) sendLoop(ctx context.Context, out *outbox, name string, send func(html string) error)`: logic cũ giữ nguyên, chỉ thay `b.out` bằng `out`, thay chữ "Telegram" trong log bằng `name`.
  - `Bot` thêm `zalo *Zalo` (nil khi không cấu hình) và `zout *outbox`.
  - `func (b *Bot) notify(...)`: giữ hành vi cũ, thêm `if b.zalo != nil && b.cfg.ZaloAlerts { b.zout.add(html, now) }`.
  - `func (b *Bot) notifyZalo(html string)`: `b.zout.add(html, time.Now())` khi `b.zalo != nil`. Đây là `emit` của relay.
  - `Run`: `go b.sendLoop(ctx, b.out, "Telegram", ...)`. Khi `b.zalo != nil` thì thêm `go b.sendLoop(ctx, b.zout, "Zalo", func(h string) error { return b.zalo.Send(ctx, b.cfg.ZaloChatID, h) })`. Khi `cfg.GitHubEnabled()` thì chạy `http.Server{Addr: cfg.GitHubListen, Handler: hook, ReadHeaderTimeout: 5s}` và `go relay(...)`; `ctx` xong thì `Shutdown`; lỗi listen thì log, không giết bot.
  - `main.go`: `if len(os.Args) > 1 && os.Args[1] == "zalo-chats"` thì gọi `NewZalo(...).RawUpdates` rồi in JSON thô. Cần `BOT_ZALO_TOKEN`, không cần chat_id. Đặt nhánh này trước `LoadConfig`, hoặc cho nó tự đọc env, để chưa có chat_id vẫn chạy được.

- [ ] **Step 1: Write the failing test**

```go
func TestNotifyMirrorsToZaloOnlyWhenOn(t *testing.T) // Bot{cfg: ZaloAlerts false, zalo: &Zalo{}} → zout rỗng sau notify; ZaloAlerts true → zout có 1 tin; Telegram outbox luôn có 1
```

- [ ] **Step 2: Run** `go test ./...`. Expected: FAIL (compile).
- [ ] **Step 3: Implement** các thay đổi ở trên; cập nhật các chỗ đang gọi `sendLoop`.
- [ ] **Step 4: Run** `gofmt -l .` (rỗng) và `go test ./...`. Expected: PASS toàn bộ, kể cả test cũ.
- [ ] **Step 5: README**: thêm mục "Zalo + GitHub Project" gồm bảng biến (Task 3) và quy trình dựng lại:
  1. Tạo bot trên bot.zapps.me, lấy token, đặt vào `BOT_ZALO_TOKEN` trong `/opt/erg/bot/bot.env` (mode 600).
  2. Thêm bot vào nhóm, @mention bot một lần, chạy `set -a; . /opt/erg/bot/bot.env; set +a; /opt/erg/bot/erg-ops-bot zalo-chats` để lấy `chat.id` của nhóm, đặt vào `BOT_ZALO_CHAT_ID`.
  3. Cloudflare Tunnel: thêm public hostname `bot.erg.edu.vn` → `http://127.0.0.1:8790`.
  4. GitHub org → Settings → Webhooks: URL `https://bot.erg.edu.vn/github`, content type `application/json`, secret = `BOT_GITHUB_WEBHOOK_SECRET` (sinh bằng `openssl rand -hex 32`), sự kiện **Issues** + **Projects v2 items**.
  5. Fine-grained PAT của org, chỉ quyền đọc: Issues, Pull requests, Projects. Đặt vào `BOT_GITHUB_TOKEN`; số project vào `BOT_GITHUB_PROJECT_NUMBER`, link vào `BOT_GITHUB_PROJECT_URL`.
  6. `systemctl restart erg-ops-bot`, rồi kéo thử một issue sang cột khác.
  Ghi rõ: Telegram vẫn là kênh lệnh; `BOT_ZALO_ALERTS=on` để nhận thêm cảnh báo vận hành ở Zalo.
- [ ] **Step 6: Commit** `feat(bot): post GitHub Project changes to a Zalo group`, mở PR vào `main`.

---

## Ngoài phạm vi (có chủ đích)

- ~~Lệnh qua Zalo~~: đã làm (lệnh đọc dùng chung bảng, lệnh hành động gõ kèm TOTP, `/giao /taoviec /trangthai /viec`); Zalo nhận cả cảnh báo Alertmanager, `deploy.sh`, `backup.sh`, `uptime.yml` song song Telegram.
- Báo khi issue mới được thêm vào Project (`projects_v2_item.created`); bảng ghép GitHub login → tên thật / @mention Zalo.
- Outbox ghi xuống đĩa (vẫn giữ `shortcut:` sẵn có trong `notify.go:17`).
- Bỏ hẳn Telegram (chạy song song một thời gian rồi mới tắt).
