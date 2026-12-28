package main

import (
	"fmt"
	"log"
	"os"
	"strconv"
	"strings"
	"time"
	_ "time/tzdata" // the static binary has no system zoneinfo
)

type Config struct {
	Token        string
	AllowedIDs   map[int64]bool
	NotifyChatID int64
	TOTPSecret   string // base32; empty means actions only need a confirm button
	PromURL      string
	AMURL        string
	Project      string   // docker compose project, containers are <project>-<service>-1
	Watch        []string // other compose projects (staging) whose containers are watched but never acted on
	DockerDir    string
	EnvFile      string
	BackupScript string
	BackupLog    string
	BackupDirs   []string
	AuditLog     string
	Location     *time.Location
	ReportHour   int

	HeartbeatURL   string   // outside dead-man's switch, pinged every minute; empty disables it
	AliveFile      string   // last-alive stamp, read at start to say how long the bot was silent
	ProbeLocalURL  string   // backend /ready through nginx; "off" disables both probes
	ProbePublicURL string   // the same through the public name and the tunnel; "off" disables it
	Required       []string // compose services that must exist even if the bot never saw them
	CheckURLs      []string // extra addresses /check tries besides the two probe URLs

	// Zalo runs beside Telegram: the same notifications go to both, and the same commands work in both.
	ZaloToken   string // empty disables Zalo
	ZaloChatID  string // group or user that receives notifications: server and deploys only
	ZaloGroups  string // file with the groups that registered with /register, and for which kind of message
	NoticeLog   string // file with the teacher notices each group already got
	BugLog      string // file with what teachers reported, by issue number
	FEDeployed  string // file where the frontend's deploy.sh writes the commit that is live
	ZaloAPI     string
	ZaloAllowed map[string]bool // Zalo user ids allowed to give commands

	// GitHub: org webhook in, task commands out.
	GitHubListen      string // address of the webhook listener; empty disables it
	GitHubSecret      string
	GitHubToken       string // fine-grained PAT: Issues read/write on the repos, Projects read/write on the org
	GitHubAPI         string
	GitHubOrg         string
	GitHubProject     int      // Project (v2) number in the org
	GitHubRepos       []string // repos the bot reports and assigns in; the first is the default
	GitHubUsers       map[string]string
	GitHubNewStatus   string // Status a new task gets
	GitHubStatusField string
}

func offIsEmpty(v string) string {
	if v == "off" {
		return ""
	}
	return v
}

func env(key, def string) string {
	if v := strings.TrimSpace(os.Getenv(key)); v != "" {
		return v
	}
	return def
}

func LoadConfig() (Config, error) {
	c := Config{
		Token:        env("BOT_TELEGRAM_TOKEN", ""),
		AllowedIDs:   map[int64]bool{},
		TOTPSecret:   strings.ToUpper(strings.ReplaceAll(env("BOT_TOTP_SECRET", ""), " ", "")),
		PromURL:      env("BOT_PROMETHEUS_URL", "http://127.0.0.1:9090"),
		AMURL:        env("BOT_ALERTMANAGER_URL", "http://127.0.0.1:9093"),
		Project:      env("BOT_COMPOSE_PROJECT", "erg"),
		Watch:        strings.Fields(strings.ReplaceAll(offIsEmpty(env("BOT_WATCH_PROJECTS", "erg-stg,erg-fe-stg")), ",", " ")),
		DockerDir:    env("BOT_DOCKER_DIR", "/opt/erg/ops/docker"),
		BackupScript: env("BOT_BACKUP_SCRIPT", "/opt/erg/ops/backup/backup.sh"),
		BackupLog:    env("BOT_BACKUP_LOG", "/opt/erg/ops/backup/backup.log"),
		BackupDirs:   strings.Split(env("BOT_BACKUP_DIRS", "/opt/erg/ops/backup/data,/opt/erg/backups"), ","),
		AuditLog:     env("BOT_AUDIT_LOG", "/opt/erg/bot/audit.log"),

		HeartbeatURL:   env("BOT_HEARTBEAT_URL", ""),
		AliveFile:      env("BOT_ALIVE_FILE", "/opt/erg/bot/last-alive"),
		ProbeLocalURL:  offIsEmpty(env("BOT_PROBE_LOCAL_URL", "http://127.0.0.1:8080/ready")),
		ProbePublicURL: offIsEmpty(env("BOT_PROBE_PUBLIC_URL", "https://api.erg.edu.vn/ready")),
		Required:       strings.Split(env("BOT_REQUIRED_SERVICES", "backend,nginx,postgres,redis-state,redis-cache"), ","),
		CheckURLs: strings.Split(env("BOT_CHECK_URLS",
			"https://lms.erg.edu.vn/,http://127.0.0.1:8081/,http://127.0.0.1:8180/ready,http://127.0.0.1:8181/"), ","),
	}
	c.EnvFile = env("BOT_ENV_FILE", c.DockerDir+"/.env.production")
	if c.Token == "" {
		return c, fmt.Errorf("BOT_TELEGRAM_TOKEN is required")
	}
	for _, raw := range strings.Split(env("BOT_ALLOWED_USER_IDS", ""), ",") {
		if raw = strings.TrimSpace(raw); raw == "" {
			continue
		}
		id, err := strconv.ParseInt(raw, 10, 64)
		if err != nil {
			return c, fmt.Errorf("BOT_ALLOWED_USER_IDS: %q is not a number", raw)
		}
		c.AllowedIDs[id] = true
	}
	if len(c.AllowedIDs) == 0 {
		return c, fmt.Errorf("BOT_ALLOWED_USER_IDS is required: the bot controls the server")
	}
	notify, err := strconv.ParseInt(env("BOT_NOTIFY_CHAT_ID", "0"), 10, 64)
	if err != nil {
		return c, fmt.Errorf("BOT_NOTIFY_CHAT_ID: %v", err)
	}
	c.NotifyChatID = notify
	if c.TOTPSecret != "" {
		if _, err := decodeBase32(c.TOTPSecret); err != nil {
			return c, fmt.Errorf("BOT_TOTP_SECRET is not base32: %v", err)
		}
	}
	if c.Location, err = time.LoadLocation(env("BOT_TIMEZONE", "Asia/Ho_Chi_Minh")); err != nil {
		return c, err
	}
	if c.ReportHour, err = strconv.Atoi(env("BOT_REPORT_HOUR", "8")); err != nil || c.ReportHour < -1 || c.ReportHour > 23 {
		return c, fmt.Errorf("BOT_REPORT_HOUR must be 0-23, or -1 to disable")
	}
	return c, loadZaloGitHub(&c)
}

func splitList(v string) []string { return strings.Fields(strings.ReplaceAll(v, ",", " ")) }

func loadZaloGitHub(c *Config) error {
	c.ZaloToken = env("BOT_ZALO_TOKEN", "")
	c.ZaloChatID = env("BOT_ZALO_CHAT_ID", "")
	c.ZaloAPI = env("BOT_ZALO_API_URL", "https://bot-api.zaloplatforms.com")
	c.ZaloAllowed = map[string]bool{}
	for _, id := range splitList(env("BOT_ZALO_ALLOWED_USER_IDS", "")) {
		c.ZaloAllowed[id] = true
	}

	c.ZaloGroups = env("BOT_ZALO_GROUPS_FILE", "/opt/erg/bot/zalo-groups.json")
	c.NoticeLog = env("BOT_NOTICE_LOG", "/opt/erg/bot/teacher-notices.json")
	c.BugLog = env("BOT_TEACHER_BUGS_FILE", "/opt/erg/bot/teacher-bugs.json")
	c.FEDeployed = env("BOT_FE_DEPLOYED_FILE", "/opt/erg/fe/DEPLOYED")

	c.GitHubListen = offIsEmpty(env("BOT_GITHUB_LISTEN", "127.0.0.1:8790"))
	c.GitHubSecret = env("BOT_GITHUB_WEBHOOK_SECRET", "")
	c.GitHubToken = env("BOT_GITHUB_TOKEN", "")
	c.GitHubAPI = env("BOT_GITHUB_API_URL", "https://api.github.com")
	c.GitHubOrg = env("BOT_GITHUB_ORG", "eduriseglobalvn")
	c.GitHubRepos = splitList(env("BOT_GITHUB_REPOS", "erg-system,erg-spring-boot"))
	c.GitHubNewStatus = env("BOT_GITHUB_NEW_STATUS", "Todo")
	c.GitHubStatusField = env("BOT_GITHUB_STATUS_FIELD", "Status")
	c.GitHubUsers = map[string]string{}
	for _, pair := range splitList(env("BOT_GITHUB_USERS", "")) {
		name, login, ok := strings.Cut(pair, "=")
		if !ok || name == "" || login == "" {
			return fmt.Errorf("BOT_GITHUB_USERS: %q is not ten=login", pair)
		}
		c.GitHubUsers[strings.ToLower(name)] = strings.TrimPrefix(login, "@")
	}
	if n := env("BOT_GITHUB_PROJECT_NUMBER", "0"); n != "" {
		p, err := strconv.Atoi(n)
		if err != nil || p < 0 {
			return fmt.Errorf("BOT_GITHUB_PROJECT_NUMBER: %q is not a number", n)
		}
		c.GitHubProject = p
	}
	if len(c.GitHubRepos) == 0 {
		return fmt.Errorf("BOT_GITHUB_REPOS is empty")
	}
	if c.ZaloToken != "" && len(c.ZaloAllowed) == 0 {
		log.Printf("Zalo: BOT_ZALO_ALLOWED_USER_IDS trống, chỉ lệnh /id dùng được")
	}
	return nil
}
