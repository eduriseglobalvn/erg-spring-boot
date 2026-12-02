package main

import (
	"strings"
	"testing"
)

func TestAliasNamesStagingAndFrontend(t *testing.T) {
	for _, c := range []struct{ project, service, container, want string }{
		{"erg", "backend", "erg-backend-1", "backend"},
		{"erg-stg", "backend", "erg-stg-backend-1", "stg-backend"},
		{"erg-fe", "erg-fe", "erg-system-fe", "fe"},
		{"erg-fe-stg", "erg-fe", "erg-system-fe-stg", "stg-fe"},
		{"", "", "stray", "stray"},
	} {
		if got := alias("erg", c.project, c.service, c.container); got != c.want {
			t.Errorf("alias(%q, %q) = %q, want %q", c.project, c.service, got, c.want)
		}
	}
}

func TestShortImageCutsCommitSha(t *testing.T) {
	if got := shortImage("erg-spring:e871c861d457c8fa99cbf1f064abdc25005b9c3d-jvm"); got != "erg-spring:e871c861-jvm" {
		t.Fatal(got)
	}
	if got := shortImage("nginx:1.27-alpine"); got != "nginx:1.27-alpine" {
		t.Fatal(got)
	}
}

func TestMaskEnvHidesSecretLookingValues(t *testing.T) {
	out := maskEnv("TZ=Asia/Ho_Chi_Minh\nSPRING_DATASOURCE_PASSWORD=hunter22\nJWT_SIGNING_KEY=abc\nDATABASE_URL=jdbc:postgresql://db/erg\nJAVA_OPTS=-Xmx2g")
	for _, leaked := range []string{"hunter22", "abc", "jdbc"} {
		if strings.Contains(out, leaked) {
			t.Fatalf("leaked %q in:\n%s", leaked, out)
		}
	}
	if !strings.Contains(out, "TZ=Asia/Ho_Chi_Minh") || !strings.Contains(out, "JAVA_OPTS=-Xmx2g") || !strings.Contains(out, "SPRING_DATASOURCE_PASSWORD=***") {
		t.Fatalf("plain values or names lost:\n%s", out)
	}
}

func TestSensitivePathRefusesCredentialFiles(t *testing.T) {
	for _, p := range []string{"/run/secrets/db", "/app/.env.production", "/etc/ssl/private/server.key", "/proc/1/environ", "/etc/shadow", "/home/u/.ssh/id_rsa"} {
		if !sensitivePath.MatchString(p) {
			t.Errorf("%s must be refused", p)
		}
	}
	for _, p := range []string{"/etc/nginx/nginx.conf", "/app/application.yml", "/var/log/nginx/error.log"} {
		if sensitivePath.MatchString(p) {
			t.Errorf("%s must be readable", p)
		}
	}
}

func TestSummarizeAccessCountsUsersApartFromProbes(t *testing.T) {
	raw := strings.Join([]string{
		`2026-12-02T13:20:11.1Z {"client":"1.1.1.1","method":"GET","uri":"/ready","status":"200","request_time":"0.003","ua":"Blackbox Exporter/0.27.0"}`,
		`2026-12-02T13:20:12.1Z {"client":"2.2.2.2","method":"GET","uri":"/api/v1/lms/attempts/01a236fa-5865-73a5-92c8-1f20cfe0ada9?x=1","status":"200","request_time":"0.120","ua":"Mozilla"}`,
		`2026-12-02T13:20:13.1Z {"client":"2.2.2.2","method":"GET","uri":"/api/v1/lms/attempts/02b236fa-5865-73a5-92c8-1f20cfe0ada9","status":"500","request_time":"2.5","ua":"Mozilla"}`,
		`2026-12-02T13:20:14.1Z {"client":"3.3.3.3","method":"POST","uri":"/api/v1/auth/login","status":"401","request_time":"0.050","ua":"Mozilla"}`,
		`2026/12/02 13:45:52 [warn] 23#23: a client request body is buffered to a temporary file`,
	}, "\n")
	out := summarizeAccess(raw, "")
	for _, want := range []string{
		"3 request của người dùng · 2 địa chỉ khác nhau · 1 lượt dò",
		"2xx 1", "4xx 1", "5xx 1",
		"     2  GET /api/v1/lms/attempts/{id}",
		"     1  500 GET /api/v1/lms/attempts/{id}",
		"  2500 ms  500 GET /api/v1/lms/attempts/{id}",
	} {
		if !strings.Contains(out, want) {
			t.Errorf("missing %q in:\n%s", want, out)
		}
	}
	if only := summarizeAccess(raw, "login"); !strings.Contains(only, "1 request của người dùng") {
		t.Errorf("filter not applied:\n%s", only)
	}
}

func TestAfterTagKeepsTimeAndMessage(t *testing.T) {
	if got := afterTag("2026-12-02T13:10:05+0000 erg cloudflared[8444]: WRN Connection terminated"); got != "13:10 WRN Connection terminated" {
		t.Fatal(got)
	}
}
