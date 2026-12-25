#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BRANCH="${GEOZEN_DEPLOY_BRANCH:-$(git -C "$ROOT" branch --show-current)}"
SIGNER_DIR="$ROOT/vendor/tiktok-signer"
SIGNER_COMMIT="271ce9a4f5c8d2eda7c2899dc38f58c4a40b7d7e"
SIGNER_MARKER="$SIGNER_DIR/.geozen-built-commit"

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

command -v node >/dev/null 2>&1 || fail "Node.js is not installed."
command -v npm >/dev/null 2>&1 || fail "npm is not installed."
NODE_MAJOR="$(node -p 'Number(process.versions.node.split(".")[0])')"
if (( NODE_MAJOR < 22 )); then
  fail "The self-hosted ttl-live signer requires Node.js 22 or newer; found $(node --version)."
fi

if [[ ! -d "$SIGNER_DIR/.git" ]]; then
  mkdir -p "$(dirname "$SIGNER_DIR")"
  git clone --filter=blob:none --no-checkout https://github.com/RemakeLive/tiktok-signer.git "$SIGNER_DIR" || fail "Could not clone the self-hosted TikTok signer."
fi

if [[ ! -s "$SIGNER_DIR/packages/tiktok-live/dist/index.js" || ! -f "$SIGNER_MARKER" || "$(cat "$SIGNER_MARKER")" != "$SIGNER_COMMIT" ]]; then
  echo "GEOZEN build: preparing pinned self-hosted TikTok signer ($SIGNER_COMMIT)..."
  git -C "$SIGNER_DIR" sparse-checkout init --cone || fail "Could not configure sparse checkout for the signer."
  git -C "$SIGNER_DIR" sparse-checkout set packages/tiktok-live || fail "Could not select ttl-live package files."
  git -C "$SIGNER_DIR" fetch --depth 1 origin "$SIGNER_COMMIT" || fail "Could not fetch pinned signer revision."
  git -C "$SIGNER_DIR" checkout --detach "$SIGNER_COMMIT" || fail "Could not select pinned signer revision."
  npm --prefix "$SIGNER_DIR/packages/tiktok-live" install --no-audit --no-fund || fail "ttl-live dependency installation failed."
  npm --prefix "$SIGNER_DIR/packages/tiktok-live" run build || fail "ttl-live build failed."
  printf '%s\n' "$SIGNER_COMMIT" > "$SIGNER_MARKER"
else
  echo "GEOZEN build: pinned ttl-live signer is already built; skipping reinstall."
fi

NODE_MODULES="$ROOT/backend/song-request/node_modules"
if [[ ! -d "$NODE_MODULES/express" || ! -d "$NODE_MODULES/socket.io" || ! -d "$NODE_MODULES/yt-search" || ! -d "$NODE_MODULES/dotenv" ]]; then
  echo "GEOZEN build: installing GEOZEN Node production dependencies..."
  npm --prefix "$ROOT/backend/song-request" install --omit=dev --no-audit --no-fund --no-package-lock || fail "GEOZEN Node dependency installation failed."
else
  echo "GEOZEN build: Song Request dependencies are already installed; skipping reinstall."
fi

[[ -s "$SIGNER_DIR/packages/tiktok-live/dist/index.js" ]] || fail "ttl-live build did not produce dist/index.js."
[[ -s "$ROOT/backend/process-supervisor.mjs" ]] || fail "GEOZEN process supervisor is missing."
[[ -s "$ROOT/backend/tiktok-live-listener-node/src/server.js" ]] || fail "GEOZEN self-hosted listener source is missing."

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
