# ERG ops bot

Telegram bot (@erg_server_bot) that watches and operates the production server. Go, standard library only,
one static binary, runs on the server as systemd unit `erg-ops-bot` (user `erg`, group `docker`).

- Read commands: `/status /services /service /logs /errors /top /db /alerts /backups /disk /report /testalert /help`.
- Look inside (read-only, `peek.go`): `/ps` (every container, staging and frontend too), `/inside /procs /ls /cat /env`
  for one container, `/access` (nginx traffic summary), `/pg` (running queries, locks, table sizes), `/jvm`, `/check`
  (entry addresses over IPv4 and IPv6), `/tunnel`, `/host`, `/journal`, `/logins`, `/images`, `/audit`.
  Container names for these: the service (`backend`), `fe`, or `stg-<service>` (`stg-backend`, `stg-fe`). Programs and
  SQL are fixed; `/cat` refuses paths that look like credentials and `/env` hides values of secret-looking names.
  Actions still only touch the production project.
- Actions (need a TOTP code when `BOT_TOTP_SECRET` is set, else a confirm button): `/restart /backup /rollback /prune`.
- Watchdog: messages when a container is down ≥ 60 s, recovers or restarts; auto-restarts the backend after 3 min
  unhealthy, at most 3 times an hour. Daily report at `BOT_REPORT_HOUR` (Asia/Ho_Chi_Minh).

What the bot tells the notify chat without being asked:

| Event | Message | How it is seen |
|---|---|---|
| Container unhealthy, exited, restarted by Docker, recovered | 🔴 / 🔁 / ✅ | `docker ps` + `docker inspect` every 30 s |
| Container still starting after 60 s | 🟡 | same |
| Container gone (removed, never created) | 🔴 "không còn trên máy" | every container seen before, plus `BOT_REQUIRED_SERVICES` |
| Deploy or rollback: a service runs another image, then is healthy | 🚀 "đổi bản A → B", ✅ "bản mới đã chạy ổn" | image name from `docker inspect` |
| Backend not ready although its container is healthy (Redis down, hung) | 🔴 "Backend không sẵn sàng" | `BOT_PROBE_LOCAL_URL`, 10 s timeout |
| Users cannot get in although the server is fine (tunnel, network) | 🌐 | `BOT_PROBE_PUBLIC_URL`, only checked while the local probe passes |
| Docker itself does not answer | 🔴 | `docker ps` failing for 60 s |
| Bot started | says whether the machine rebooted or only the bot restarted, and for how long nothing was watched | `BOT_ALIVE_FILE` stamp + `/proc/uptime` |

`deploy.sh` sends its own 🚀 start, ✅ done and ❌ failed (with the step and whether production was touched) to the same
chat. It runs the copy already on the server, so the first deploy that carries a new `deploy.sh` still uses the old one.

Notifications go through a queue: when Telegram cannot be reached they are kept (up to 200, in memory) and sent in
order once it answers, marked with how late they are.

**The whole server down** (power, network, disk) cannot be reported from the server. Set `BOT_HEARTBEAT_URL` to a
check URL of an outside dead-man's-switch service: the bot requests it every minute, and that service sends the
Telegram message when the requests stop. Until it is set, nothing reports a dead server.

`/testalert` pushes a fake alert through Alertmanager, to check that Alertmanager's own Telegram route works.
- Only allow-listed Telegram user IDs get answers. Log text is redacted (tokens, passwords, emails, phones) before sending.
- Shares the token with Alertmanager. Alertmanager only sends; the bot is the only `getUpdates` reader. Never run
  a second copy (another server, a laptop) with the same token: the two would steal each other's updates.

Config: `/opt/erg/bot/bot.env` (mode 600), see `config.go` for every `BOT_*` variable and its default.

## Zalo and GitHub Project (runs beside Telegram)

One bot, a kind of message per Zalo group:

| Kind | Gets |
|---|---|
| `notification` | Server and deploys only: watchdog, boot, daily report, alerts (the bot polls `BOT_ALERTMANAGER_URL` every 30 s and posts 🔴 new / ✅ ended) |
| `lms`, the teachers | What was fixed or changed, and whether it is live |

An allow-listed person picks the kind in the group itself: `@bot /register lms`, `/register notification`, `/register off`;
`/register` alone tells what the group gets. The choice is kept in `BOT_ZALO_GROUPS_FILE`. The main notification group
(`BOT_ZALO_CHAT_ID`) is fixed: `deploy.sh`, `backup.sh` and `uptime.yml` send there too, and to no other group.

GitHub events (issue assigned/unassigned, opened, closed, reopened, Status changes on the org Project) go to Telegram
only. Telegram stays required; to drop it later, Telegram code and config are untouched.

### The teachers' group

- The text is the `## Tin cho giáo viên` section of a pull request, in plain Vietnamese.
- **Every release tells the teachers by itself** (the owner's wish, 29/12/2026): when a pull request into `main` has that
  section, the bot sends it once, "✅ ĐÃ LÊN TRANG THẬT", after production runs it. No label, no approval. A release without
  the section sends nothing. So the section holds everything teachers need to know of that release, and is right before
  the merge: a message that went out cannot be taken back.
- To tell something outside a release, use a pull request into `dev`: **the owner approves the text first**, then it gets
  the label `bao-giao-vien`, and the group hears "🛠 ĐÃ SỬA XONG, CHỜ LÊN TRANG THẬT" once merged and "✅ ĐÃ LÊN TRANG
  THẬT" once live. Do not label it when the release says the same: the group would read it twice.
- Every 2 minutes the bot looks for these pull requests (`teacher_notice.go`) and compares them with the commits production
  runs. Each notice goes out once per group (`BOT_NOTICE_LOG`), with or without the label. A failure is told on Telegram.
- A change that needs both repositories: put the section only on the one released last (the frontend).
- A teacher writes `@bot /bug <nội dung>` (or `@bot báo lỗi <nội dung>`): the bot opens an issue in the first `BOT_GITHUB_REPOS` repository (label
  `gv-bao-loi`), answers its link and sends a copy to Telegram. The issue holds the words, as the owner chose on 28/12/2026
  although the repository is public; emails, phones and secrets are masked, people mentioned with @ are left out, and who reported it stays in Telegram. Server
  commands do not run in this group, not even for allow-listed people.
  A photo with those words as its caption counts too; the photo goes to Telegram, never into a public issue. A photo that mentions the bot and has no
  caption the bot can read is still recorded, and the log says so.
- `@bot /issue` lists the issues of both repositories: today's, and this month's still open, with the state of each.
  `/issue open` lists everything still open, `/issue today`, `/issue yesterday` and `/issue 27/12`
  everything created on that day, `/issue month` everything created this month. It works in every chat, for
  everyone, with the same answer. "Đang làm" means the issue has an assignee; "Đã lên trang thật" is worked out like the
  message below.
- `/bug` works in every group, and the answer about the fix goes to the group that reported it. In a private chat it is for
  allow-listed people only.
- Command names are English. The Vietnamese names used until 28/12/2026 (`/dangky`, `/giao`, `/taoviec`, `/trangthai`,
  `/viec`) still work but are not shown.
- **When a report is fixed, close its issue as completed**, once the fix is in `dev`. The bot then tells the group that
  reported it, with the teacher's own words (`teacher_bugs.go`), after production runs everything that was in `dev` of both
  repositories when the issue was closed. Closed as "not planned" or "duplicate", the group hears nothing. Closed again
  after a reopen, it is told again. `Fixes #N` closes the issue when the release reaches `main`, which works too.
- All of this needs `BOT_GITHUB_TOKEN`: a fine-grained token on the two repositories with Issues read/write, Pull requests read
  and Contents read.

| Variable | Meaning |
|---|---|
| `BOT_ZALO_TOKEN` | Zalo bot token (bot.zapps.me). Empty = Zalo off |
| `BOT_ZALO_CHAT_ID` | Group chat id that gets server and deploy notices (`/id` in the group shows it) |
| `BOT_ZALO_GROUPS_FILE` / `BOT_NOTICE_LOG` | Default `/opt/erg/bot/zalo-groups.json` / `teacher-notices.json`, written by the bot |
| `BOT_TEACHER_BUGS_FILE` | Default `/opt/erg/bot/teacher-bugs.json`: who reported what, by issue number. Holds names, so it stays on the server |
| `BOT_FE_DEPLOYED_FILE` | Default `/opt/erg/fe/DEPLOYED`: the live frontend commit |
| `BOT_ZALO_ALLOWED_USER_IDS` | Comma list of Zalo user ids allowed to run commands. Required with a token |
| `BOT_ZALO_API_URL` | Default `https://bot-api.zaloplatforms.com` |
| `BOT_GITHUB_LISTEN` | Webhook listener, default `127.0.0.1:8790`, `off` to disable |
| `BOT_GITHUB_WEBHOOK_SECRET` | Org webhook secret (HMAC check) |
| `BOT_GITHUB_TOKEN` | Fine-grained PAT: Issues read/write, Pull requests read, Contents read on the repos; Projects read/write on the org for the task commands |
| `BOT_GITHUB_ORG` / `BOT_GITHUB_REPOS` | `eduriseglobalvn` / `erg-system,erg-spring-boot` (first repo is the default) |
| `BOT_GITHUB_PROJECT_NUMBER` | Number of the org Project v2 |
| `BOT_GITHUB_STATUS_FIELD` / `BOT_GITHUB_NEW_STATUS` | `Status` / `Todo` |
| `BOT_GITHUB_USERS` | Short names for devs: `an=an-dev,binh=binh-gh` |

`deploy.sh` reads `ZALO_BOT_TOKEN` and `ZALO_CHAT_ID` from `.env.production`; `backup.sh` from its environment;
`uptime.yml` from GitHub secrets of the same names. Missing values skip Zalo silently.

Zalo commands (only allow-listed ids; in the group mention the bot): every read command above, plus

- `/assign 12 an [Doing]`: assign issue 12 (or `erg-spring-boot#12`, or the issue URL) to `an`, add it to the Project
  and set Status (default `BOT_GITHUB_NEW_STATUS`).
- `/newtask [repo] an [BUG][LMS] Tiêu đề`: create the issue (title must follow `[Loại][Module]`), assign, add to Project.
- `/setstatus 12 Done`: set the Project Status.
- `/tasks [an]`: open issues, optionally only one dev's.
- Actions (`/restart backend 123456`): the TOTP code goes last; there are no buttons on Zalo.

Set up once:

1. Create the bot on bot.zapps.me, add it to the team group, send `/id` there, put the chat id and user ids in `bot.env`.
2. Org settings → Webhooks: `https://bot.erg.edu.vn/github`, content type JSON, the secret, events *Issues* and
   *Projects v2 items*.
3. Cloudflare tunnel: public hostname `bot.erg.edu.vn` → `http://127.0.0.1:8790`. Only `/github` answers.
4. Fine-grained PAT as above in `BOT_GITHUB_TOKEN`; `ZALO_BOT_TOKEN`/`ZALO_CHAT_ID` in `.env.production` and GitHub
   secrets. Restart `erg-ops-bot`.

Build and install (from a checkout, Docker needed, no local Go):

```bash
docker run --rm -v "$PWD/ops/bot:/src" -w /src -e CGO_ENABLED=0 -e GOOS=linux -e GOARCH=amd64 golang:1.24-alpine \
  sh -c 'go test ./... && go build -trimpath -ldflags="-s -w" -o erg-ops-bot .'
ssh erg@ssh.erg.edu.vn mkdir -p /tmp/botinst
scp ops/bot/erg-ops-bot ops/bot/install.sh ops/bot/erg-ops-bot.service erg@ssh.erg.edu.vn:/tmp/botinst/
ssh erg@ssh.erg.edu.vn bash /tmp/botinst/install.sh /tmp/botinst/erg-ops-bot
```

Run one read command by hand on the server: `set -a; . /opt/erg/bot/bot.env; set +a; /opt/erg/bot/erg-ops-bot run status`.

## Server log

Changes made on `erg@ssh.erg.edu.vn` for this bot. Names only, never secret values.

- **2026-12-22, Zalo + GitHub Project build.** Pulled `golang:1.24-alpine` on the server (no Go installed) and built
  from `origin/main` (c310e222) in `/tmp/botinst`: `go vet`, `go test` ok, binary 7.6 MB. Old binary kept as
  `/opt/erg/bot/erg-ops-bot.prev-2026-12-22`. Ran `install.sh`, service active, `/tmp/botinst` removed.
  Owner added `BOT_ZALO_TOKEN` to `bot.env` and `ZALO_BOT_TOKEN` to `/opt/erg/ops/docker/.env.production`.
  Not yet set: `BOT_ZALO_CHAT_ID`, `BOT_ZALO_ALLOWED_USER_IDS` (only `/id` works until then),
  `BOT_GITHUB_WEBHOOK_SECRET` (`:8790` stays closed until set), `BOT_GITHUB_TOKEN`, tunnel hostname.
  Undo: `sudo cp /opt/erg/bot/erg-ops-bot.prev-2026-12-22 /opt/erg/bot/erg-ops-bot && sudo systemctl restart erg-ops-bot`.
- **2026-12-24, clearer alert messages.** Built from `origin/main` (26a7cff0) on a dev machine with the command above,
  sha256 `a9725e48…`, installed with `install.sh`, service active, `/tmp/botinst` removed. `bot.env` and the unit file
  unchanged. Undo: `sudo cp /opt/erg/bot/erg-ops-bot.prev-2026-12-24 /opt/erg/bot/erg-ops-bot && sudo systemctl restart erg-ops-bot`.
  Found while checking: since 2026-12-22 04h UTC Zalo answers `422 You are not permitted to send messages to this chat_id`
  for the group and for the owner's own chat, so no Zalo notice arrives. Token and chat id are right (`getMe` answers).
  Telegram is not affected. Cause still open.
- **2026-12-24, second install the same day.** Built from 43b9541a (erg-spring-boot#250, before its merge, so the deploy
  that follows raises no false "erg-backend-next" alarm), sha256 `a0ea1670…`, installed with `install.sh`, service active,
  `/tmp/botinst` removed. Undo: the same `cp` and restart with `erg-ops-bot.prev-2026-12-24b`. The owner paused Zalo and
  uses Telegram only for now; the Zalo settings stay as they are.
- **2026-12-25, new Zalo group.** Owner gave a new group id. Changed `BOT_ZALO_CHAT_ID` in `bot.env`, `ZALO_CHAT_ID` in
  `/opt/erg/ops/docker/.env.production` and the GitHub secret `ZALO_CHAT_ID`; restarted `erg-ops-bot`, service active.
  A test message to the new group was accepted (HTTP 200), so the 422 above does not affect this group so far.
  Undo: copy back the `.bak-zalo-20261225` file next to each env file, restart, and set the GitHub secret back.
- **2026-12-27, messages per Zalo group.** Built from `dev` (37f1c491), sha256 `180b4d8e…`, installed with `install.sh`,
  service active. On 28/12 the owner registered the teachers' group with `/dangky lms` and added `BOT_GITHUB_TOKEN` to
  `bot.env`. Undo: the same `cp` and restart with `erg-ops-bot.prev-2026-12-27`.
- **2026-12-28, bug reports kept out of public issues.** Built from `dev` (1b0f900d), sha256 `078d1cce…`, installed with
  `install.sh`, service active. Undo: the same `cp` and restart with `erg-ops-bot.prev-2026-12-28`, which writes the words of
  a report into public issues.
- **2026-12-28, `/bug`.** Built from `dev` (164b4a17), sha256 `3ec44a67…`, installed with `install.sh` at 10:35 (Vietnam time),
  service active. Undo: the same `cp` and restart with `erg-ops-bot.prev-2026-12-28b`.
- **2026-12-28, the ticket's link and words.** Built from `dev` (8fbed2e8), sha256 `38df2fee…`, installed with `install.sh` at
  11:20 (Vietnam time), service active. Undo: the same `cp` and restart with `erg-ops-bot.prev-2026-12-28c`.
- **2026-12-28, `/issue`.** Built from `dev` (0ebab4fa), sha256 `3daf992c…`, installed with `install.sh` at 11:56 (Vietnam
  time), service active. Undo: the same `cp` and restart with `erg-ops-bot.prev-2026-12-28d`.
