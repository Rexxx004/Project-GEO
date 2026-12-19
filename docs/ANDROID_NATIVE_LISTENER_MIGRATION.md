# GEOZEN Native TikTok LIVE Listener Migration

Status: audit complete; native transport integration not yet enabled.

## Current GEOZEN path

- `FloatingMonitorService` opens an authenticated WebSocket to the Cloudflare Worker at `/v1/live/ws`.
- The Worker relays events; it does not collect TikTok Webcast events.
- `backend/song-request/src/server.js` owns the current `tiktok-live-connector` listener and publishes normalized events to Socket.IO and the Cloudflare relay.
- Therefore, removing the Node listener today would stop real TikTok events from reaching GEOZEN. Keep it until the Android replacement passes device tests.

## Candidate native transport

The audited candidate is `RemakeLive/tiktok-signer` (MIT-licensed workspace). It contains:
- an Android JNI bridge (`TtlNative` / `TtlEvents`);
- a Rust mobile crate with a QuickJS Webcast signing implementation;
- a native live transport with WebSocket, protobuf event decoding, acknowledgements, and reconnect handling;
- an Android build script targeting API 26 and Android ABIs.

This is materially more suitable than the older Java TikTokLiveJava client. That older client is not a safe drop-in for GEOZEN Android because its JVM networking/runtime assumptions do not match Android, and its signing path may require a separate signer service.

## Required integration design

1. Add the native Rust/JNI transport as a pinned, auditable dependency. Build `libttl_sign_mobile.so` for GEOZEN's supported ABIs in CI; do not download an unpinned binary at runtime.
2. Add a GEOZEN-owned Android foreground service for LIVE event collection. It must start only for an active/explicitly requested listener session, expose connection state, and stop/disconnect cleanly.
3. Resolve the active creator's LIVE room and obtain the required Webcast guest/session cookies. Do not assume the GEOZEN OAuth access token is a TikTok Webcast cookie; these are separate credentials.
4. Normalize native event JSON into one GEOZEN event model and fan it out locally to the floating monitor, overlay renderer, event alerts, and song-request command handler.
5. Keep Cloudflare only as an optional relay for remote clients/webhooks. Local monitor and overlays must not depend on it.
6. Move listener-dependent song-request command handling to the local event pipeline while retaining the existing Audius search/queue/player service as needed. Ensure host/moderator permissions remain enforced.
7. Add explicit status states: idle, resolving, connecting, connected, reconnecting, failed, and stopped. Redact cookies, signed URLs, and tokens from logs.
8. Only remove the Node TikTok listener after real-device tests prove comments, gifts (including completed streaks), follows, shares, joins, likes, questions, reconnect, LIVE end, and background operation.

## Device and performance acceptance

- Test on Android 14 / Realme 9 Pro+ (API 34), and at least one newer Android API if available.
- Confirm the foreground service notification and Android 14 foreground-service declarations are valid.
- Run a sustained 30-minute LIVE event session while GEOZEN is encoding/streaming; monitor dropped events, memory growth, CPU use, heat, and stream stability.
- Confirm screen-off/background reconnect and clean shutdown.
- Verify the local event path still works with Cloudflare relay disabled.
- Do not mark the migration complete based only on CI compilation; a real TikTok LIVE session is required.

## Safety and rollout

- Keep the existing Node listener and relay as a fallback during the migration.
- Do not change TikTok OAuth client credentials, token encryption keys, or existing app signing.
- Do not expose TikTok cookies, Webcast signing data, relay secrets, or stream keys in logs or client-visible configuration.
- The Webcast transport is unofficial/reverse-engineered and may need updates when TikTok changes its protocol. It is not a documented general-purpose official LIVE events API.
