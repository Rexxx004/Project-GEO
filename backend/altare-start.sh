#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="$ROOT/backend/song-request/.env"
NODE_LOG="${GEOZEN_NODE_LOG:-/tmp/geozen-node.log}"
LISTENER_LOG="${GEOZEN_LISTENER_LOG:-/tmp/geozen-listener.log}"

fail() {
  echo "GEOZEN startup failed: $*" >&2
  for log in "$NODE_LOG" "$LISTENER_LOG"; do
    if [[ -s "$log" ]]; then
      echo "--- Last 60 lines: $log ---" >&2
      tail -n 60 "$log" >&2 || true
    fi
  done
  exit 1
}

if [[ -f "$ENV_FILE" ]]; then
  set -a
  # shellcheck disable=SC1090
  . "$ENV_FILE"
  set +a
else
  echo "GEOZEN startup note: backend/song-request/.env not found; using container environment variables." >&2
fi

PORT="${GEOZEN_NODE_PORT:-${ALLOCATION_PORT:-${PORT:-${SERVER_PORT:-8787}}}}"
: "${GEOZEN_LISTENER_CONTROL_PORT:=8788}"
: "${GEOZEN_LISTENER_MAX_CONCURRENT_LISTENERS:=10}"
: "${GEOZEN_LIVE_RELAY_URL:=http://127.0.0.1:$PORT}"
GEOZEN_LISTENER_CONTROL_URL="http://127.0.0.1:$GEOZEN_LISTENER_CONTROL_PORT"
GEOZEN_NODE_LOG="$NODE_LOG"
GEOZEN_LISTENER_LOG="$LISTENER_LOG"
export PORT GEOZEN_LISTENER_CONTROL_PORT GEOZEN_LISTENER_MAX_CONCURRENT_LISTENERS
export GEOZEN_LIVE_RELAY_URL GEOZEN_LISTENER_CONTROL_URL GEOZEN_NODE_LOG GEOZEN_LISTENER_LOG

if [[ -z "${GEOZEN_SONG_REQUEST_TOKEN:-}" || ${#GEOZEN_SONG_REQUEST_TOKEN} -lt 32 ]]; then
  fail "GEOZEN_SONG_REQUEST_TOKEN is missing or shorter than 32 characters."
fi
if [[ -z "${GEOZEN_OAUTH_BASE_URL:-}" ]]; then
  echo "GEOZEN startup warning: GEOZEN_OAUTH_BASE_URL is empty; session validation will fail." >&2
fi
if [[ -z "${GEOZEN_CLOUDFLARE_RELAY_URL:-}" || -z "${GEOZEN_CLOUDFLARE_RELAY_SECRET:-}" ]]; then
  echo "GEOZEN startup warning: GEOZEN_CLOUDFLARE_RELAY_URL or GEOZEN_CLOUDFLARE_RELAY_SECRET is empty; Cloudflare relay forwarding is disabled." >&2
fi

command -v node >/dev/null 2>&1 || fail "Node.js is not installed."
NODE_MAJOR="$(node -p 'Number(process.versions.node.split(".")[0])')"
if (( NODE_MAJOR < 22 )); then
  fail "ttl-live requires Node.js 22 or newer; found $(node --version)."
fi

[[ -s "$ROOT/backend/process-supervisor.mjs" ]] || fail "GEOZEN process supervisor is missing."
[[ -s "$ROOT/backend/song-request/src/server.js" ]] || fail "GEOZEN Song Request service source is missing."
[[ -s "$ROOT/backend/tiktok-live-listener-node/src/server.js" ]] || fail "GEOZEN self-hosted TikTok listener source is missing."
[[ -s "$ROOT/vendor/tiktok-signer/packages/tiktok-live/dist/index.js" ]] || fail "The pinned ttl-live signer has not been built."

mkdir -p "$(dirname "$NODE_LOG")" "$(dirname "$LISTENER_LOG")"
echo "GEOZEN startup: handing both backend services to the independent process supervisor."
SUPERVISOR_PID=""
STOPPING=0

shutdown_supervisor() {
  STOPPING=1
  if [[ -n "$SUPERVISOR_PID" ]] && kill -0 "$SUPERVISOR_PID" 2>/dev/null; then
    kill -TERM "$SUPERVISOR_PID" 2>/dev/null || true
    wait "$SUPERVISOR_PID" 2>/dev/null || true
  fi
  exit 0
}
trap shutdown_supervisor INT TERM

while true; do
  node "$ROOT/backend/process-supervisor.mjs" &
  SUPERVISOR_PID=$!
  set +e
  wait "$SUPERVISOR_PID"
  STATUS=$?
  set -e
  SUPERVISOR_PID=""
  if (( STOPPING )); then exit 0; fi
  echo "GEOZEN supervisor exited (status $STATUS); watchdog restarting it in 5 seconds." >&2
  sleep 5
done
