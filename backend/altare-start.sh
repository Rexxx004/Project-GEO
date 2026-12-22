#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="$ROOT/backend/song-request/.env"
NODE_DIR="$ROOT/backend/song-request"
JAR="$ROOT/backend/tiktok-live-listener/target/tiktok-live-listener-1.0.0.jar"
NODE_PID=""
JAVA_PID=""
NODE_LOG="${GEOZEN_NODE_LOG:-/tmp/geozen-node.log}"
JAVA_LOG="${GEOZEN_JAVA_LOG:-/tmp/geozen-java.log}"

fail() {
  echo "GEOZEN startup failed: $*" >&2
  for log in "$NODE_LOG" "$JAVA_LOG"; do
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
if [[ ! -f "$JAR" ]]; then
  fail "TikTok listener JAR is missing: $JAR (build with: cd backend/tiktok-live-listener && mvn -B -ntp package)"
fi

# Prefer the dedicated web allocation. SERVER_PORT is the sandbox SSH port.
PORT="${GEOZEN_NODE_PORT:-${ALLOCATION_PORT:-${PORT:-${SERVER_PORT:-8787}}}}"
: "${GEOZEN_LISTENER_CONTROL_PORT:=8788}"
if [[ -n "${GEOZEN_LIVE_RELAY_URL:-}" && ! "$GEOZEN_LIVE_RELAY_URL" =~ ^http://(127\.0\.0\.1|localhost)(:|/|$) ]]; then
  echo "GEOZEN startup warning: ignoring external GEOZEN_LIVE_RELAY_URL for internal JVM sidecar; using http://127.0.0.1:$PORT" >&2
  GEOZEN_LIVE_RELAY_URL="http://127.0.0.1:$PORT"
fi
: "${GEOZEN_LIVE_RELAY_URL:=http://127.0.0.1:$PORT}"
: "${GEOZEN_LISTENER_CONTROL_URL:=http://127.0.0.1:$GEOZEN_LISTENER_CONTROL_PORT}"
export PORT GEOZEN_LISTENER_CONTROL_PORT GEOZEN_LIVE_RELAY_URL GEOZEN_LISTENER_CONTROL_URL

if [[ -z "${GEOZEN_SONG_REQUEST_TOKEN:-}" || ${#GEOZEN_SONG_REQUEST_TOKEN} -lt 32 ]]; then
  fail "GEOZEN_SONG_REQUEST_TOKEN is missing or shorter than 32 characters."
fi
if [[ -z "${EULER_API_KEY:-}" ]]; then
  echo "GEOZEN startup warning: EULER_API_KEY is empty; listener authentication will not work." >&2
fi
if [[ -z "${GEOZEN_OAUTH_BASE_URL:-}" ]]; then
  echo "GEOZEN startup warning: GEOZEN_OAUTH_BASE_URL is empty; session validation will fail." >&2
fi
if [[ -z "${GEOZEN_CLOUDFLARE_RELAY_URL:-}" || -z "${GEOZEN_CLOUDFLARE_RELAY_SECRET:-}" ]]; then
  echo "GEOZEN startup warning: GEOZEN_CLOUDFLARE_RELAY_URL or GEOZEN_CLOUDFLARE_RELAY_SECRET is empty; Cloudflare relay forwarding is disabled." >&2
fi

mkdir -p "$(dirname "$NODE_LOG")" "$(dirname "$JAVA_LOG")"
: > "$NODE_LOG"
: > "$JAVA_LOG"

cleanup() {
  local exit_status=$?
  trap - EXIT INT TERM
  if [[ -n "$JAVA_PID" ]] && kill -0 "$JAVA_PID" 2>/dev/null; then
    kill "$JAVA_PID" 2>/dev/null || true
  fi
  if [[ -n "$NODE_PID" ]] && kill -0 "$NODE_PID" 2>/dev/null; then
    kill "$NODE_PID" 2>/dev/null || true
  fi
  [[ -n "$JAVA_PID" ]] && wait "$JAVA_PID" 2>/dev/null || true
  [[ -n "$NODE_PID" ]] && wait "$NODE_PID" 2>/dev/null || true
  exit "$exit_status"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

cd "$NODE_DIR"
node src/server.js >>"$NODE_LOG" 2>&1 &
NODE_PID=$!

cd "$ROOT"
java -jar "$JAR" >>"$JAVA_LOG" 2>&1 &
JAVA_PID=$!

sleep 3
if ! kill -0 "$NODE_PID" 2>/dev/null; then
  fail "Node relay exited during startup (port $PORT)."
fi
if ! kill -0 "$JAVA_PID" 2>/dev/null; then
  fail "Euler listener exited during startup (control port $GEOZEN_LISTENER_CONTROL_PORT)."
fi

echo "GEOZEN Song Request relay process is running (port $PORT; log $NODE_LOG)."
echo "GEOZEN Euler listener process is running (control port $GEOZEN_LISTENER_CONTROL_PORT; log $JAVA_LOG)."

set +e
wait -n "$NODE_PID" "$JAVA_PID"
STATUS=$?
set -e
echo "A GEOZEN service process exited (status $STATUS); stopping the other process." >&2
fail "One service exited unexpectedly. Inspect the logs above."
