#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="$ROOT/backend/song-request/.env"
NODE_DIR="$ROOT/backend/song-request"
JAR="$ROOT/backend/tiktok-live-listener/target/tiktok-live-listener-1.0.0.jar"
NODE_PID=""
JAVA_PID=""

if [[ ! -f "$ENV_FILE" ]]; then
  echo "GEOZEN startup failed: backend/song-request/.env is missing." >&2
  exit 1
fi
if [[ ! -f "$JAR" ]]; then
  echo "GEOZEN startup failed: TikTok listener JAR is missing. Build it with Maven first." >&2
  exit 1
fi

set -a
# shellcheck disable=SC1090
. "$ENV_FILE"
set +a

# Altare exposes the assigned allocation through SERVER_PORT; keep the listener control API private.
if [[ -n "${SERVER_PORT:-}" ]]; then PORT="$SERVER_PORT"; fi
: "${PORT:=8787}"
: "${GEOZEN_LISTENER_CONTROL_PORT:=8788}"
: "${GEOZEN_LIVE_RELAY_URL:=http://127.0.0.1:$PORT}"
: "${GEOZEN_LISTENER_CONTROL_URL:=http://127.0.0.1:$GEOZEN_LISTENER_CONTROL_PORT}"
export PORT GEOZEN_LISTENER_CONTROL_PORT GEOZEN_LIVE_RELAY_URL GEOZEN_LISTENER_CONTROL_URL

if [[ -z "${GEOZEN_SONG_REQUEST_TOKEN:-}" || ${#GEOZEN_SONG_REQUEST_TOKEN} -lt 32 ]]; then
  echo "GEOZEN startup failed: GEOZEN_SONG_REQUEST_TOKEN is missing or too short." >&2
  exit 1
fi
if [[ -z "${EULER_API_KEY:-}" ]]; then
  echo "GEOZEN startup warning: EULER_API_KEY is empty; TikTok LIVE listener will not authenticate." >&2
fi

cleanup() {
  trap - EXIT INT TERM
  [[ -n "$JAVA_PID" ]] && kill "$JAVA_PID" 2>/dev/null || true
  [[ -n "$NODE_PID" ]] && kill "$NODE_PID" 2>/dev/null || true
  [[ -n "$JAVA_PID" ]] && wait "$JAVA_PID" 2>/dev/null || true
  [[ -n "$NODE_PID" ]] && wait "$NODE_PID" 2>/dev/null || true
}
trap cleanup EXIT INT TERM

cd "$NODE_DIR"
node src/server.js &
NODE_PID=$!

sleep 2
if ! kill -0 "$NODE_PID" 2>/dev/null; then
  echo "GEOZEN startup failed: Node relay exited. Check /tmp/geozen-node.log." >&2
  exit 1
fi
echo "GEOZEN Song Request relay started (port $PORT)."

cd "$ROOT"
java -jar "$JAR" &
JAVA_PID=$!
echo "GEOZEN Euler listener started (control port $GEOZEN_LISTENER_CONTROL_PORT)."

set +e
wait -n "$NODE_PID" "$JAVA_PID"
STATUS=$?
set -e
echo "A GEOZEN service process exited (status $STATUS); stopping the other process."
exit "$STATUS"
