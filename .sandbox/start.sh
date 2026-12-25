#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BRANCH="${GEOZEN_DEPLOY_BRANCH:-$(git -C "$ROOT" branch --show-current)}"

fail() {
  echo "GEOZEN deploy failed: $*" >&2
  exit 1
}

if [[ ! -d "$ROOT/.git" ]]; then
  fail "Git repository not found at $ROOT"
fi
if [[ -z "$BRANCH" ]]; then
  fail "Could not determine deployment branch; set GEOZEN_DEPLOY_BRANCH."
fi

if [[ "${GEOZEN_AUTO_UPDATE:-1}" == "1" ]]; then
  echo "GEOZEN auto-update: fetching origin/$BRANCH..."
  git -C "$ROOT" fetch --prune origin "$BRANCH" || fail "Git fetch failed."
  if ! git -C "$ROOT" diff --quiet || ! git -C "$ROOT" diff --cached --quiet; then
    fail "Tracked local changes detected. Refusing to overwrite them; commit or restore them first."
  fi
  git -C "$ROOT" merge --ff-only "origin/$BRANCH" || fail "Fast-forward update failed. Local branch may have diverged."
  echo "GEOZEN source is now at $(git -C "$ROOT" rev-parse --short HEAD)."
else
  echo "GEOZEN auto-update disabled by GEOZEN_AUTO_UPDATE=0."
fi

bash "$ROOT/backend/build.sh" || fail "GEOZEN backend build preparation failed."

SUPERVISOR_PID_FILE="${GEOZEN_SUPERVISOR_PID_FILE:-/tmp/geozen-supervisor.pid}"
SUPERVISOR_LOG="${GEOZEN_SUPERVISOR_LOG:-/tmp/geozen-supervisor.log}"

if [[ -f "$SUPERVISOR_PID_FILE" ]]; then
  EXISTING_PID="$(cat "$SUPERVISOR_PID_FILE" 2>/dev/null || true)"
  if [[ "$EXISTING_PID" =~ ^[0-9]+$ ]] && kill -0 "$EXISTING_PID" 2>/dev/null; then
    EXISTING_COMMAND="$(ps -p "$EXISTING_PID" -o args= 2>/dev/null || true)"
    if [[ "$EXISTING_COMMAND" == *"$ROOT/backend/process-supervisor.mjs"* || "$EXISTING_COMMAND" == *"$ROOT/backend/altare-start.sh"* ]]; then
      echo "GEOZEN supervisor is already running (PID $EXISTING_PID); leaving it untouched."
      exit 0
    fi
  fi
  rm -f "$SUPERVISOR_PID_FILE"
fi

mkdir -p "$(dirname "$SUPERVISOR_LOG")"
nohup bash "$ROOT/backend/altare-start.sh" </dev/null >>"$SUPERVISOR_LOG" 2>&1 &
SUPERVISOR_PID=$!
printf '%s\\n' "$SUPERVISOR_PID" > "$SUPERVISOR_PID_FILE"
sleep 2
if ! kill -0 "$SUPERVISOR_PID" 2>/dev/null; then
  rm -f "$SUPERVISOR_PID_FILE"
  echo "GEOZEN supervisor failed to detach. Last log lines:" >&2
  tail -n 80 "$SUPERVISOR_LOG" >&2 || true
  fail "The detached backend supervisor did not stay running."
fi

echo "GEOZEN backend supervisor detached successfully (PID $SUPERVISOR_PID)."
echo "Song Request and TikTok LIVE listener now run independently of this SSH shell."
echo "Supervisor log: $SUPERVISOR_LOG"
