#!/bin/sh
set -eu
node /app/src/server.js &
NODE_PID=$!
java -jar /app/tiktok-live-listener.jar &
JAVA_PID=$!
shutdown() {
  kill "$NODE_PID" "$JAVA_PID" 2>/dev/null || true
  wait "$NODE_PID" 2>/dev/null || true
  wait "$JAVA_PID" 2>/dev/null || true
}
trap shutdown INT TERM
while kill -0 "$NODE_PID" 2>/dev/null && kill -0 "$JAVA_PID" 2>/dev/null; do
  sleep 2
done
if ! kill -0 "$NODE_PID" 2>/dev/null; then
  wait "$NODE_PID" || true
else
  wait "$JAVA_PID" || true
fi
shutdown
exit 1
