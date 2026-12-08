#!/usr/bin/env bash
# The only thing the CI deploy keys may run. In ~erg/.ssh/authorized_keys:
#   command="bash /opt/erg/ops/docker/ci-entry.sh",restrict ssh-ed25519 AAAA... github-actions-deploy
#   command="bash /opt/erg/ops/docker/ci-entry.sh staging",restrict ssh-ed25519 AAAA... github-actions-deploy-staging
# The second key (the staging branch's) can only touch the staging stack.
# The key's holder (GitHub Actions) sends one of:
#   status <target>         -> prints the deployed commit, or "none"
#   deploy <target> <sha>   (source tar of that commit on stdin)
# <target> is backend|frontend for production (/opt/erg, compose project erg) and
# backend-stg|frontend-stg for staging (/opt/erg-stg, compose project erg-stg).
# Anything else is refused, so a leaked key cannot open a shell or read .env.production.
set -Eeuo pipefail
read -r action target sha _ <<<"${SSH_ORIGINAL_COMMAND:-}"
ROOT=/opt/erg
case "${target:-}" in
  backend) container=erg-backend-1 ;;
  frontend) container=erg-system-fe ;;
  backend-stg) container=erg-stg-backend-1 ROOT=/opt/erg-stg; export ERG_ENV=staging ;;
  frontend-stg) container=erg-system-fe-stg ROOT=/opt/erg-stg; export ERG_ENV=staging ;;
  *) echo "ci-entry: unknown target" >&2; exit 64 ;;
esac
if [ "${1:-}" = staging ] && [ "${ERG_ENV:-}" != staging ]; then
  echo "ci-entry: this key only deploys staging" >&2; exit 64
fi
case "$action" in
  status)
    rev=
    # The frontend container outlives releases (its deploy.sh swaps files in the volume), so its label is stale.
    case "$target" in frontend*) rev=$(cat "$ROOT/fe/DEPLOYED" 2>/dev/null) || rev= ;; esac
    [ -n "$rev" ] || rev=$(docker inspect -f '{{index .Config.Labels "org.opencontainers.image.revision"}}' "$container" 2>/dev/null) || rev=
    echo "${rev:-none}"
    ;;
  deploy)
    [[ ${sha:-} =~ ^[0-9a-f]{40}$ ]] || { echo "ci-entry: sha must be 40 hex characters" >&2; exit 64; }
    # One deploy at a time on this machine, staging included: every build takes all four cores.
    exec 9>/opt/erg/.deploy.lock
    flock -w 3600 9 || { echo "ci-entry: another deploy held the lock for an hour" >&2; exit 75; }
    if [ "${target%-stg}" = backend ]; then
      # Each stack runs its own copy of deploy.sh (every deploy replaces it); staging's first run starts from production's.
      [ -f "$ROOT/ops/docker/deploy.sh" ] || install -D -m 750 /opt/erg/ops/docker/deploy.sh "$ROOT/ops/docker/deploy.sh"
      bash "$ROOT/ops/docker/deploy.sh" "$sha"
    else
      rm -rf "$ROOT/fe-src" && mkdir -p "$ROOT/fe-src" && tar xf - -C "$ROOT/fe-src"
      bash "$ROOT/fe-src/deploy/docker/deploy.sh" "$sha"
    fi
    ;;
  *) echo "ci-entry: unknown action" >&2; exit 64 ;;
esac
