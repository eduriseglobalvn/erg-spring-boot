#!/usr/bin/env bash
# Deploy one commit to the ERG server. Run from a checkout:
#   git -c core.autocrlf=false archive <sha> | ssh erg@ssh.erg.edu.vn bash /opt/erg/ops/docker/deploy.sh <sha>
# (the script on the server is replaced by the commit's copy on every run)
# autocrlf=false matters on Windows: otherwise the archive carries CRLF and the shell scripts break.
# Steps: unpack source, pull the JVM image GitHub built (or build it here), back up Postgres, rehearse the migrations and startup on a
# restored copy (isolated network, workers off), then switch the backend and wait for health.
# Migrations are forward-only: a failed rehearsal stops before production is touched.
# The switch drops no request: a second backend with the new image ($NEXT, workers off) joins nginx's
# "backend" upstream, the main container is replaced behind it, then $NEXT is stopped. The old and the new
# code share the database for about two minutes, so a commit whose new migrations drop, rename or tighten
# something is switched the old way instead (stop, then start: about a minute without the backend).
# shortcut: RealtimeHub subscribers live in one JVM, so while two backends run a /ws client may miss events
# until it reconnects (it gets fresh state then); put Redis pub/sub behind RealtimeHub.publish to close that.
set -Eeuo pipefail
SHA=${1:?usage: deploy.sh <git-sha> (source tar on stdin)}
# ERG_ENV=staging (set by ci-entry.sh for the *-stg targets) deploys the second stack on the same machine:
# its own compose project, volumes, env file and port. It has no monitoring stack; production's watches the host.
case ${ERG_ENV:-production} in
  production) ROOT=/opt/erg P=erg ENV_NAME=.env.production LABEL=Production FE=erg-system-fe ;;
  staging) ROOT=/opt/erg-stg P=erg-stg ENV_NAME=.env.staging LABEL=Staging FE=erg-system-fe-stg ;;
  *) echo "deploy.sh: ERG_ENV must be production or staging" >&2; exit 64 ;;
esac
DOCKER_DIR=$ROOT/ops/docker
ENV_FILE=$DOCKER_DIR/$ENV_NAME
export ERG_SPRING_ENV_FILE=$ENV_NAME # compose.native.yml's env_file for the backend
IMAGE=erg-spring:$SHA-jvm
C="docker compose -p $P --env-file $ENV_FILE -f $DOCKER_DIR/compose.yml -f $DOCKER_DIR/compose.native.yml"
RECREATE=
if [ "$P" = erg ]; then C="$C -f $DOCKER_DIR/compose.monitor.yml"; RECREATE="alertmanager prometheus grafana node-exporter"; fi
STEP=start SWITCHED=0 CHANGES=
NEXT=$P-backend-next
log() { STEP=$*; echo "=== [$(date -u +%H:%M:%S)] $*"; }
wait_healthy() {
  local s
  for _ in $(seq 1 90); do
    s=$(docker inspect -f '{{.State.Health.Status}} {{.State.Running}}' "$1")
    case "$s" in "healthy true") return 0;; *false) ;; unhealthy*) break;; esac; sleep 2 # not running: its restart policy may bring it back
  done
  echo "$1 did not become healthy ($s)"; docker logs "$1" 2>&1 | grep -E 'ERROR|FAILED|Caused by' | tail -20; return 1
}

# Telegram notice to the ops chat, with the alert bot's token. The token goes through curl's stdin config so it
# never shows in `ps`. Without a token this does nothing, and a failed send never fails the deploy.
envval() { grep -E "^$1=" "$ENV_FILE" | tail -n1 | cut -d= -f2- || true; }
# $1 is Telegram HTML. If Telegram refuses it (a tag cut or missing), the same text goes out plain: a notice is never lost to its looks.
notify() {
  local token chat html plain url
  html="<b>[THÔNG BÁO] [DEPLOY $LABEL]</b>
$1"
  plain=$(sed -e 's/<[^>]*>//g' -e 's/&lt;/</g' -e 's/&gt;/>/g' -e 's/&amp;/\&/g' <<<"$html")
  token=$(envval TELEGRAM_BOT_TOKEN); chat=$(envval TELEGRAM_CHAT_ID)
  [ -n "$token" ] && [ -n "$chat" ] || return 0
  url="url = \"https://api.telegram.org/bot$token/sendMessage\""
  curl -fsS -m 15 -o /dev/null -K - --data-urlencode "chat_id=$chat" -d parse_mode=HTML -d disable_web_page_preview=true \
    --data-urlencode "text=$html" <<<"$url" \
    || curl -fsS -m 15 -o /dev/null -K - --data-urlencode "chat_id=$chat" --data-urlencode "text=$plain" <<<"$url" || true
  zalo_send "$(envval ZALO_BOT_TOKEN)" "$(envval ZALO_CHAT_ID)" "$plain"
}
# Turns the "• PR #12: title" lines into Telegram HTML: grouped by kind of change, module in bold, number linking to the PR.
pretty_changes() { # $1 GitHub repository
  awk -v repo="$1" '
    /^… / { more = $0; next }
    {
      line = $0; num = mod = ""; kind = 4
      sub(/^• /, "", line)
      if (match(line, /^PR #[0-9]+: /)) { num = substr(line, 5, RLENGTH - 6); line = substr(line, RLENGTH + 1) }
      gsub(/&/, "\\&amp;", line); gsub(/</, "\\&lt;", line); gsub(/>/, "\\&gt;", line)
      low = tolower(line)
      if (low ~ /^(\[feature\]|feat[(:!])/) kind = 1
      else if (low ~ /^(\[bug\]|(hot)?fix[(:!])/) kind = 2
      else if (low ~ /^(\[ui\]|style[(:!])/) kind = 3
      if (kind < 4) sub(/^\[[^]]*\] */, "", line)
      if (match(line, /^\[[^]]*\] */) || match(line, /^[a-z]+\([^)]*\)!?: */)) {
        mod = substr(line, 1, RLENGTH); line = substr(line, RLENGTH + 1)
        sub(/^[a-z]*[[(]/, "", mod); sub(/[])]!?:? *$/, "", mod)
        mod = "<b>" toupper(substr(mod, 1, 1)) substr(mod, 2) "</b>: "
      } else sub(/^[a-z]+!?: */, "", line)
      group[kind] = group[kind] "\n• " mod toupper(substr(line, 1, 1)) substr(line, 2) \
        (num == "" ? "" : " (<a href=\"https://github.com/" repo "/pull/" num "\">#" num "</a>)")
    }
    END {
      split("✨ Tính năng mới|🐛 Sửa lỗi|🎨 Giao diện|🔧 Thay đổi khác", title, "|")
      for (k = 1; k <= 4; k++) if (group[k] != "") printf "\n\n<b>%s</b>%s", title[k], group[k]
      if (more != "") printf "\n%s", more
    }'
}
cheer() {
  local lines=("🎉 Xong rồi, mời cả nhà dùng thử!" "☕ Lên sóng êm đẹp, làm ly cà phê thôi!" "💪 Thêm một bước nữa, cảm ơn cả đội!" "🌟 Hàng mới về, F5 là thấy!" "🏁 Về đích an toàn!")
  echo "${lines[RANDOM % ${#lines[@]}]}"
}
# Same notice to the Zalo group while both channels run side by side. JSON body, escaped by hand (no jq on the host).
zalo_send() {
  [ -n "$1" ] && [ -n "$2" ] || return 0
  local s=${3//\\/\\\\}; s=${s//\"/\\\"}; s=${s//$'\n'/\\n}
  curl -fsS -m 15 -o /dev/null -K - -H 'Content-Type: application/json' \
    --data-raw "{\"chat_id\":\"$2\",\"text\":\"$s\"}" \
    <<<"url = \"https://bot-api.zaloplatforms.com/bot$1/sendMessage\"" || true
}
on_error() {
  [ "$BASHPID" = "$$" ] || return 0 # a failure inside $(...) is reported once, by the main shell
  trap - ERR
  local state="$LABEL chưa bị đụng, vẫn chạy bản cũ."
  if [ "$SWITCHED" = 1 ]; then
    state="$LABEL ĐÃ bắt đầu chuyển sang bản mới và chưa ổn: xem /logs backend, cân nhắc /rollback."
    # Back to the image that was running. Migrations are forward-only and stay applied; the rehearsal
    # above already proved the new schema starts, and the previous image ignores newer migrations.
    if [ -n "${PREVIOUS:-}" ] && [ "$PREVIOUS" != "$IMAGE" ]; then
      sed -i "s|^ERG_APP_IMAGE=.*|ERG_APP_IMAGE=$PREVIOUS|" "$ENV_FILE"
      if [ "$(docker inspect -f '{{.Config.Image}} {{.State.Health.Status}}' $P-backend-1 2>/dev/null)" = "$PREVIOUS healthy" ]; then
        # The new image failed beside it: `up` would restart the one backend that serves, a minute of 502s for nothing.
        state="Bản mới không khởi động được; $LABEL vẫn chạy $PREVIOUS, không bị ngắt."
      elif $C up -d --no-deps backend && wait_healthy $P-backend-1; then
        state="Bản mới không ổn nên đã TỰ QUAY LẠI $PREVIOUS, backend healthy. Migration của bản mới vẫn nằm trong database."
      else
        state="Bản mới không ổn và quay lại $PREVIOUS cũng KHÔNG healthy: cần người xử lý ngay (/logs backend)."
      fi
    fi
  fi
  # The second backend goes only when the main one serves; otherwise it may be the only one answering.
  if [ "$(docker inspect -f '{{.State.Health.Status}}' $P-backend-1 2>/dev/null)" = healthy ]; then
    docker rm -f $NEXT >/dev/null 2>&1 || true
  fi
  notify "❌ <b>Deploy backend bị lỗi</b> <code>${SHA:0:7}</code>
📍 Bước \"$STEP\" (dòng $1), sau $((SECONDS / 60)) phút
👉 $state$CHANGES"
}
trap 'on_error $LINENO' ERR

# SRV-04: never run with a blank database/Redis password or one still equal to an old sample value from
# .env.production.example. Compared as SHA-256 so neither the samples nor the secrets are printed.
SAMPLE_SECRET_SHA256="99be40432fc38c1333a4ea4fbf3ea2975250ff1ff2283d9c476e73f852d5a859
c4444892486cacdd43119d3dde018ffcede47c132abe6546833b3c3c8c5e2369
28943b3628c7826d337002105b6e761008612e1381aaf26ee45fa742ffbb5648
39dc3b58ddbb2aecd1183adc61f93db338d59e3f759d6015cc798ed43f35c390
3b612c75a7b5048a435fb6ec81e52ff92d6d795a8b5a9c17070f6a63c97a53b2
e4a24e57bbcd91378ccd19bf08ba96e29d8bf5f1acfc55f61c5c2697c1ad1e0b"
check_secrets() {
  local name value bad=0 grafana=GRAFANA_PASSWORD
  [ "${P:-erg}" = erg ] || grafana= # staging has no Grafana
  for name in POSTGRES_PASSWORD POSTGRES_RUNTIME_PASSWORD REDIS_STATE_PASSWORD REDIS_CACHE_PASSWORD MONGO_PASSWORD $grafana ERG_BOOTSTRAP_ADMIN_PASSWORD; do
    value=$(envval "$name")
    if [ -z "$value" ]; then
      echo "$name is empty in $ENV_FILE" >&2; bad=1
    elif grep -qxF "$(printf %s "$value" | sha256sum | cut -d' ' -f1)" <<<"$SAMPLE_SECRET_SHA256"; then
      echo "$name still has a sample value from .env.production.example: rotate it (docs/runbooks/credential-rotation-p0-2.md)" >&2; bad=1
    fi
  done
  return $bad
}
if ! check_secrets; then
  notify "⛔ Deploy ${SHA:0:7} bị từ chối: mật khẩu Postgres/Redis/Grafana/admin trong $ENV_NAME trống hoặc còn giá trị mẫu. $LABEL chưa bị đụng."
  echo "Deploy stopped before touching anything." >&2; exit 1
fi

log "unpack $SHA"
rm -rf "$ROOT/src" && mkdir -p "$ROOT/src" && tar xf - -C "$ROOT/src"
# The pull requests in this deploy, listed by .github/workflows/deploy.yml (absent when deployed by hand). Not part of the image.
[ ! -s "$ROOT/src/.deploy-changes" ] || CHANGES=$(pretty_changes eduriseglobalvn/erg-spring-boot < "$ROOT/src/.deploy-changes") || CHANGES= # looks only, never a reason to stop
rm -f "$ROOT/src/.deploy-changes"
notify "🚀 <b>Backend đang lên bản mới</b> <code>${SHA:0:7}</code>, chờ vài phút nhé…"
# Deploy files come from the commit; secrets (.env.production) stay on the server.
tar cf - -C "$ROOT/src/ops/docker" --exclude='.env.production' --exclude='.env.staging' --exclude='.env.dev' . | tar xf - -C "$DOCKER_DIR"
# The copy above never deletes, and Grafana keeps showing every dashboard file it still finds: drop the ones the commit removed.
for f in "$DOCKER_DIR"/monitor/grafana/dashboards/*.json; do
  [ -e "$ROOT/src/ops/docker/monitor/grafana/dashboards/${f##*/}" ] || rm -f "$f"
done
# Prometheus, Grafana and Loki run as non-root users and must read their configs; only secrets are private.
chmod -R u=rwX,go=rX "$DOCKER_DIR" && chmod 600 "$ENV_FILE" && chmod 750 "$DOCKER_DIR/deploy.sh" && chmod -R o-rwx "$ROOT/src"
[ -f "$DOCKER_DIR/.env.dev" ] && chmod 600 "$DOCKER_DIR/.env.dev"
# Secrets the app needs but the repo must not hold: created once on a new server, never replaced
# (a new quiz-package key would stop verifying every package already signed). Back up .env.production with the data.
ensure_env() { # $1 name, $2 value used only when the name is missing or empty
  grep -q "^$1=." "$ENV_FILE" && return 0
  sed -i "/^$1=\$/d" "$ENV_FILE"
  [ -n "$(tail -c1 "$ENV_FILE")" ] && echo >> "$ENV_FILE"
  echo "$1=$2" >> "$ENV_FILE"; log "added $1 to $ENV_NAME"
}
ensure_env SECRET_QUIZ_PACKAGE_SIGNING_KEY "$(openssl rand -hex 32)"
ensure_env QUIZ_PACKAGE_PUBLIC_KEY_ID quiz-pkg-1
# Signs punch-photo URLs; a new key only expires links already handed out.
ensure_env SECRET_TK_PHOTO_URL_SIGNING_KEY "$(openssl rand -hex 32)"
# Keys the 12 h "password verified" cache in Redis; a new key only costs one full Argon2 login per user.
ensure_env SECRET_AUTH_LOGIN_CACHE_KEY "$(openssl rand -hex 32)"
# The nightly cron runs ops/backup/backup.sh; its metrics dir is read by node-exporter (non-root).
install -d -m 700 "$ROOT/ops/backup" && install -m 750 "$ROOT/src/ops/backup/backup.sh" "$ROOT/ops/backup/backup.sh"
install -d -m 755 "$ROOT/ops/backup/metrics"

# The image is built by GitHub Actions (.github/workflows/deploy.yml) and only pulled here, so a deploy no longer takes this
# machine's four cores and several GB of RAM. It is used only when it says it was built from this very commit. No image there
# (registry down, package not public, a deploy by hand): build here as before.
REMOTE=${ERG_IMAGE_REPO:-ghcr.io/eduriseglobalvn/erg-spring-boot}:$SHA-jvm
BUILT_BY=GitHub
log "pull $REMOTE"
if timeout 600 docker pull -q "$REMOTE" >/dev/null 2>&1 \
  && [ "$(docker image inspect -f '{{index .Config.Labels "org.opencontainers.image.revision"}}' "$REMOTE" 2>/dev/null)" = "$SHA" ]; then
  docker tag "$REMOTE" "$IMAGE"
  docker rmi "$REMOTE" >/dev/null 2>&1 || true # drops only the extra name
else
  BUILT_BY=server
  log "build $IMAGE (no usable image on GitHub)"
  DOCKER_BUILDKIT=1 nice -n 10 docker build -q --target jvm-runtime \
    --label org.opencontainers.image.revision="$SHA" -t "$IMAGE" "$ROOT/src" >/dev/null
fi

# A new server has no containers yet: bring up the empty database and Redis so the backup and the
# rehearsal below run exactly as on any later deploy (the rehearsal then applies every migration from V1).
if ! docker inspect $P-postgres-1 >/dev/null 2>&1; then
  log "first install: start postgres and redis"
  $C up -d postgres redis-state redis-cache
  wait_healthy $P-postgres-1
fi

log "back up postgres"
install -d -m 700 "$ROOT/backups"
DUMP=$ROOT/backups/erg-pre-$SHA-$(date -u +%Y%m%dT%H%M%SZ).dump
docker exec $P-postgres-1 pg_dump -U erg -d erg --format=custom > "$DUMP"
docker exec $P-postgres-1 pg_dumpall -U erg --roles-only --no-role-passwords > "$ROOT/backups/roles.sql"
chmod 600 "$DUMP" "$ROOT/backups/roles.sql"
# A week of pre-deploy dumps, and never fewer than the newest 10: with several deploys a day, 30 days had grown to 120 dumps
# (6.8 GB, 30/12/2026). The nightly backup (ops/backup/backup.sh) is the long-term copy.
find "$ROOT/backups" -name 'erg-pre-*.dump' -mtime +7 \
  | grep -vxF -f <(ls -1t "$ROOT"/backups/erg-pre-*.dump | head -10) | xargs -r rm -f || true

log "rehearse on a restored copy"
N=$P-rehearsal PW=$(openssl rand -hex 16)
cleanup() { docker rm -f -v $N-pg $N-redis $N-app >/dev/null 2>&1 || true; docker network rm $N >/dev/null 2>&1 || true; }
cleanup; trap cleanup EXIT
docker network create --internal $N >/dev/null
docker run -d --name $N-pg --network $N -e POSTGRES_USER=erg -e POSTGRES_PASSWORD="$PW" -e POSTGRES_DB=erg postgres:17-alpine >/dev/null
docker run -d --name $N-redis --network $N redis:8.8.0-alpine3.23 redis-server --requirepass "$PW" >/dev/null
until docker exec $N-pg pg_isready -U erg -d erg >/dev/null 2>&1; do sleep 1; done; sleep 2
docker exec -i $N-pg psql -q -U erg -d erg < "$ROOT/backups/roles.sql" 2>&1 | grep -v 'already exists' || true
docker exec -i $N-pg pg_restore -U erg -d erg --no-owner --role=erg < "$DUMP"
RUNTIME_USER=$(grep -E '^POSTGRES_RUNTIME_USER=' "$ENV_FILE" | cut -d= -f2-); RUNTIME_USER=${RUNTIME_USER:-erg_app}
docker exec $N-pg psql -q -U erg -d erg -c "alter role $RUNTIME_USER login password '$PW'"
R="redis://:$PW@$N-redis:6379"
docker run -d --name $N-app --network $N --env-file "$ENV_FILE" \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://$N-pg:5432/erg -e SPRING_DATASOURCE_USERNAME="$RUNTIME_USER" -e SPRING_DATASOURCE_PASSWORD="$PW" \
  -e SPRING_FLYWAY_USER=erg -e SPRING_FLYWAY_PASSWORD="$PW" -e FLYWAY_LOCATIONS=filesystem:/app/db/migration/postgres \
  -e SPRING_DATA_REDIS_URL="$R" -e ERG_REDIS_STATE_URL="$R" -e ERG_REDIS_CACHE_URL="$R" \
  -e SERVER_ADDRESS=0.0.0.0 -e SERVER_PORT=1606 -e ERG_TK_PHOTOS_LOCAL_ROOT=/tmp/tk-photos -e SPRING_MODULITH_RUNTIME_VERIFICATION_ENABLED=false \
  -e ERG_SCHEDULING_ENABLED=false -e ERG_OUTBOX_WORKER_ENABLED=false -e NOTIFICATIONS__WORKER__ENABLED=false \
  -e ERG_REPORTING_WORKER_ENABLED=false -e NOTIFICATIONS__PUSH__ENABLED=false -e SPRING_MAIL_HOST=mail.invalid \
  "$IMAGE" >/dev/null
wait_healthy $N-app
docker logs $N-app 2>&1 | grep -E 'Successfully applied|is up to date|Started ' | cut -c1-200
cleanup; trap - EXIT

log "switch $LABEL to $IMAGE"
PREVIOUS=$(docker inspect -f '{{.Config.Image}}' $P-backend-1 2>/dev/null || true)
# Roll (no dropped request) only when a healthy backend is serving and every migration this image adds
# leaves the schema usable by the code that is still running.
ROLL=1 WHY=
M=/app/db/migration/postgres
if [ "$(docker inspect -f '{{.State.Health.Status}}' $P-backend-1 2>/dev/null || true)" != healthy ]; then
  ROLL=0
else
  for f in $(comm -13 <(docker exec $P-backend-1 ls $M | sort) <(docker run --rm --entrypoint ls "$IMAGE" $M | sort)); do
    if grep -Eiq 'drop[[:space:]]+(table|column)|rename[[:space:]]|alter[[:space:]]+column[[:space:]].*[[:space:]]type[[:space:]]|set[[:space:]]+not[[:space:]]+null' \
      "$ROOT/src/src/main/resources/db/migration/postgres/$f"; then
      ROLL=0 WHY=$f
    fi
  done
fi
[ -z "$WHY" ] || notify "⚠️ Deploy ${SHA:0:7}: migration $WHY xoá/đổi tên/siết cột nên đổi bản kiểu cũ, backend sẽ ngắt khoảng 1 phút."
SWITCHED=1 # from here the env file names the new image, even if the container is not replaced yet
sed -i "s|^ERG_APP_IMAGE=.*|ERG_APP_IMAGE=$IMAGE|" "$ENV_FILE"
[ -n "$PREVIOUS" ] && [ "$PREVIOUS" != "$IMAGE" ] && sed -i "s|^ERG_ROLLBACK_IMAGE=.*|ERG_ROLLBACK_IMAGE=$PREVIOUS|" "$ENV_FILE"
$C config --quiet
# The backend reaches mongo by name and creates its indexes at startup: start mongo first (no-op when running).
$C up -d --no-recreate mongo
docker rm -f $NEXT >/dev/null 2>&1 || true # left behind by a deploy that was killed
if [ "$ROLL" = 1 ]; then
  log "start $IMAGE beside the running backend"
  # Same definition as the backend service, with its network alias, so nginx balances over both. Workers stay
  # off here (the jobs take no cross-instance lock); they pause only while the main container restarts.
  $C run -d --no-deps --use-aliases --name $NEXT -e ERG_SCHEDULING_ENABLED=false -e ERG_OUTBOX_WORKER_ENABLED=false \
    -e NOTIFICATIONS__WORKER__ENABLED=false -e ERG_REPORTING_WORKER_ENABLED=false backend >/dev/null
  wait_healthy $NEXT
  sleep 15 # native.conf re-resolves "backend" every 10 s: let nginx learn the second address first
  log "replace the main backend behind $NEXT"
fi
$C up -d --no-deps backend
wait_healthy $P-backend-1
if [ "$ROLL" = 1 ]; then
  sleep 15 # nginx must know the main backend's new address before the second one goes
  docker stop -t 30 $NEXT >/dev/null && docker rm $NEXT >/dev/null
fi
# Start whatever is not running yet (first install, a new service in this commit); never recreates a running one.
$C up -d --no-recreate
# Single-file bind mounts keep the old inode after the unpack, so a container sees new config only after a
# recreate. The monitoring ones are always recreated; nginx, which holds every client connection, only when
# its config text or its compose definition changed.
[ -z "$RECREATE" ] || $C up -d --no-deps --force-recreate $RECREATE
NGINX_ID=$(docker inspect -f '{{.Id}}' $P-nginx-1 2>/dev/null || true)
FORCE=
if [ "$(docker exec $P-nginx-1 cat /etc/nginx/nginx.conf /etc/nginx/conf.d/default.conf 2>/dev/null | sha256sum)" \
  != "$(cat "$DOCKER_DIR/nginx/nginx.conf" "$DOCKER_DIR/nginx/native.conf" | sha256sum)" ]; then
  FORCE=--force-recreate
fi
$C up -d --no-deps $FORCE nginx
wait_healthy $P-nginx-1
if [ "$(docker inspect -f '{{.Id}}' $P-nginx-1)" != "$NGINX_ID" ]; then
  # The frontend's nginx resolved "nginx" once at start; the recreate gave it a new address.
  docker restart "$FE" >/dev/null 2>&1 || true
fi
docker logs $P-backend-1 2>&1 | grep -E 'Successfully applied|is up to date' | cut -c1-200
# Housekeeping after every deploy of either stack, so the disk needs no cron job: drop backend images that no
# container runs and no stack names as its current or rollback image, dangling layers, and build cache older
# than a week (newer cache keeps the next build fast). A failure here never fails the deploy.
KEEP=$(docker ps -a --format '{{.Image}}'; grep -hE '^ERG_(APP|ROLLBACK)_IMAGE=' /opt/erg/ops/docker/.env.production /opt/erg-stg/ops/docker/.env.staging 2>/dev/null | cut -d= -f2-)
{
  docker images erg-spring --format '{{.Repository}}:{{.Tag}}' | grep -vxF -f <(echo "$KEEP") | xargs -r docker rmi
  docker image prune -f
  docker builder prune -f --filter until=168h
} >/dev/null 2>&1 || true
log "deployed $SHA (previous image: ${PREVIOUS:-none}, backup: $DUMP, rolled: $ROLL, image built by: $BUILT_BY)"
HOW="⚡ không gián đoạn"
[ "$ROLL" = 1 ] || HOW="⚠️ đã ngắt khoảng 1 phút"
BEFORE=${PREVIOUS#*:}
[ -z "$BEFORE" ] || BEFORE=$'\n'"↩️ Bản trước <code>${BEFORE:0:7}</code>, quay lại bằng /rollback"
notify "✅ <b>Backend đã lên bản mới</b> <code>${SHA:0:7}</code>
⏱ $((SECONDS / 60)) phút · $HOW · image build ở $BUILT_BY$CHANGES

$(cheer)$BEFORE"
