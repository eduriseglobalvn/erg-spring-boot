#!/usr/bin/env bash
# ops/mongo/import-attempt-events.sh
# One-off: copies the rows of the Postgres table attempt_events into the MongoDB collection of the same stack.
# Safe to re-run (upsert by _id). It does NOT delete anything from Postgres: drop the table in a later
# migration once the count printed at the end matches.
#   Usage (on the server, from the stack's directory):  ops/mongo/import-attempt-events.sh [env-file]
set -Eeuo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
DOCKER_DIR="$ROOT/ops/docker"
ENV_FILE="${1:-$DOCKER_DIR/.env.production}"
# shellcheck disable=SC1090
source "$ENV_FILE"

compose() { docker compose --project-directory "$DOCKER_DIR" --env-file "$ENV_FILE" -f "$DOCKER_DIR/compose.yml" "$@"; }
psql_erg() { compose exec -T postgres psql -U "${POSTGRES_USER:-erg}" -d "${POSTGRES_DB:-erg}" -At "$@"; }

# Extended JSON dates ({"$date": ...}) so receivedAt is a BSON date: the TTL index ignores strings.
SQL=$(cat <<'EOF'
select json_build_object(
  '_id', id, 'attemptId', attempt_id, 'tenantId', tenant_id, 'quizId', quiz_id, 'packageId', package_id,
  'type', type, 'questionId', question_id, 'answer', answer, 'result', result,
  'createdAt', json_build_object('$date', to_char(coalesce(created_at, received_at) at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.MS"Z"')),
  'receivedAt', json_build_object('$date', to_char(received_at at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.MS"Z"')))
from attempt_events
EOF
)

# The password reaches the tools through a config file descriptor, never the process list.
mongo_tool() {
  compose exec -T mongo bash -c \
    "$1"' -u "$MONGO_INITDB_ROOT_USERNAME" --authenticationDatabase admin --config <(printf "password: %s\n" "$MONGO_INITDB_ROOT_PASSWORD") '"$2"
}

echo "Postgres rows: $(psql_erg -c 'select count(*) from attempt_events')"
psql_erg -c "$SQL" | mongo_tool mongoimport "--db ${MONGO_DB:-erg} --collection attempt_events --mode upsert"
echo "MongoDB documents: $(compose exec -T mongo bash -c \
  'mongosh --quiet -u "$MONGO_INITDB_ROOT_USERNAME" -p "$MONGO_INITDB_ROOT_PASSWORD" --authenticationDatabase admin --eval "db.getSiblingDB(\"'"${MONGO_DB:-erg}"'\").attempt_events.countDocuments()"')"
