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

command -v npm >/dev/null 2>&1 || fail "npm is not installed."
command -v mvn >/dev/null 2>&1 || fail "Maven is not installed."

# The listener targets Java 17. Prefer the installed JDK 17 on Altare
# instead of the container's default Java (which may be Java 21).
JAVA17_HOME="${JAVA17_HOME:-/usr/lib/jvm/java-17-openjdk-amd64}"
if [[ ! -x "$JAVA17_HOME/bin/java" || ! -x "$JAVA17_HOME/bin/javac" ]]; then
  fail "JDK 17 not found at $JAVA17_HOME. Install JDK 17 or set JAVA17_HOME."
fi
export JAVA_HOME="$JAVA17_HOME"
export PATH="$JAVA_HOME/bin:$PATH"
echo "GEOZEN build Java:"
java -version
mvn -version

echo "GEOZEN build: installing Node production dependencies..."
npm --prefix "$ROOT/backend/song-request" install --omit=dev --no-audit --no-fund --no-package-lock || fail "Node dependency installation failed."

echo "GEOZEN build: packaging TikTok listener..."
mvn -B -ntp -f "$ROOT/backend/tiktok-live-listener/pom.xml" package -DskipTests || fail "TikTok listener build failed."

JAR="$ROOT/backend/tiktok-live-listener/target/tiktok-live-listener-1.0.0.jar"
[[ -s "$JAR" ]] || fail "Build completed without producing the listener JAR."

exec bash "$ROOT/backend/altare-start.sh"
