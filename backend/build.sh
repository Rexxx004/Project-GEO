#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SIGNER_DIR="$ROOT/vendor/tiktok-signer"
SIGNER_COMMIT="271ce9a4f5c8d2eda7c2899dc38f58c4a40b7d7e"
SIGNER_MARKER="$SIGNER_DIR/.geozen-built-commit"

fail() {
  echo "GEOZEN build failed: $*" >&2
  exit 1
}

command -v node >/dev/null 2>&1 || fail "Node.js is not installed."
command -v npm >/dev/null 2>&1 || fail "npm is not installed."
NODE_MAJOR="$(node -p 'Number(process.versions.node.split(".")[0])')"
if (( NODE_MAJOR < 22 )); then
  fail "GEOZEN backend requires Node.js 22 or newer; found $(node --version)."
fi

if [[ ! -d "$SIGNER_DIR/.git" ]]; then
  mkdir -p "$(dirname "$SIGNER_DIR")"
  git clone --filter=blob:none --no-checkout https://github.com/RemakeLive/tiktok-signer.git "$SIGNER_DIR" || fail "Could not clone the self-hosted TikTok signer."
fi

if [[ ! -s "$SIGNER_DIR/packages/tiktok-live/dist/index.js" || ! -d "$SIGNER_DIR/packages/tiktok-live/node_modules" || ! -f "$SIGNER_MARKER" || "$(cat "$SIGNER_MARKER")" != "$SIGNER_COMMIT" ]]; then
  echo "GEOZEN build: preparing pinned ttl-live signer ($SIGNER_COMMIT)..."
  git -C "$SIGNER_DIR" sparse-checkout init --cone || fail "Could not configure signer sparse checkout."
  git -C "$SIGNER_DIR" sparse-checkout set packages/tiktok-live || fail "Could not select signer package files."
  git -C "$SIGNER_DIR" fetch --depth 1 origin "$SIGNER_COMMIT" || fail "Could not fetch pinned signer revision."
  git -C "$SIGNER_DIR" checkout --detach "$SIGNER_COMMIT" || fail "Could not select pinned signer revision."
  npm --prefix "$SIGNER_DIR/packages/tiktok-live" install --no-audit --no-fund || fail "ttl-live dependency installation failed."
  npm --prefix "$SIGNER_DIR/packages/tiktok-live" run build || fail "ttl-live build failed."
  printf '%s\n' "$SIGNER_COMMIT" > "$SIGNER_MARKER"
else
  echo "GEOZEN build: pinned ttl-live signer is already built."
fi

if ! npm --prefix "$ROOT/backend/song-request" ls --omit=dev --depth=0 >/dev/null 2>&1; then
  echo "GEOZEN build: installing Song Request production dependencies..."
  npm --prefix "$ROOT/backend/song-request" install --omit=dev --no-audit --no-fund --no-package-lock || fail "Song Request dependency installation failed."
else
  echo "GEOZEN build: Song Request dependencies are already installed."
fi

[[ -s "$SIGNER_DIR/packages/tiktok-live/dist/index.js" ]] || fail "ttl-live build did not produce dist/index.js."
[[ -s "$ROOT/backend/process-supervisor.mjs" ]] || fail "GEOZEN process supervisor is missing."
[[ -s "$ROOT/backend/song-request/src/server.js" ]] || fail "Song Request source is missing."
[[ -s "$ROOT/backend/tiktok-live-listener-node/src/server.js" ]] || fail "TikTok listener source is missing."

echo "GEOZEN backend build completed."
