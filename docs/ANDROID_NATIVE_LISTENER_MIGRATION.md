# GEOZEN TikTok LIVE listener architecture

The listener is split between a JVM backend sidecar and the Android status UI. TikTokLiveJava `1.13.1-Release` must run on the server JVM; it is not an Android library.

## Current implementation

- `backend/tiktok-live-listener` runs TikTokLiveJava using the backend's `TIKTOK_USERNAME`, forwards normalized event payloads, and reports connection state to the Node relay using the private `GEOZEN_SONG_REQUEST_TOKEN`.
- `backend/song-request` receives those private `/internal/native-event` and `/internal/native-status` calls, handles song commands, and broadcasts events/state through Socket.IO and the configured Cloudflare relay.
- `TikTokLiveListenerService` on Android only polls the relay `/health` endpoint and exposes the server's status to the app and floating monitor. It does not open a TikTok Webcast connection and does not configure the target username.
- TikTok account OAuth is separate from Webcast event access and from RTMP publishing. Sandbox Login Kit credentials do not establish production LIVE publishing/event permissions.

## Operator configuration and validation

Configure `TIKTOK_USERNAME`, `GEOZEN_LIVE_RELAY_URL`, and `GEOZEN_SONG_REQUEST_TOKEN` in the backend deployment environment. The Android app's build requires the public relay/OAuth URLs for the corresponding features. Confirm deployment health and permissions with the service operator; repository contents alone do not prove a Cloudflare Worker or backend deployment is active.

Validate the pinned library's event mappings and reconnection behavior against a real, authorized LIVE session. CI compilation is not proof of real event delivery, platform approval, or reliable Android background operation.

## Runtime and security notes

- TikTokLiveJava is an unofficial client for TikTok's internal Webcast service, not an official TikTok API.
- OAuth access/refresh tokens are not Webcast session cookies. Do not substitute one for the other.
- Never log Webcast cookies, signed URLs, access tokens, relay secrets, or stream keys.
