# GEOZEN TikTok LIVE event architecture

The Android floating monitor connects to Euler Stream using a short-lived creator-scoped JWT from the Cloudflare Worker. TikTokLiveJava, when separately deployed, is an optional JVM backend sidecar and is not an Android library.

## Current implementation

- `FloatingMonitorService` connects to the authenticated Cloudflare Durable Object relay and obtains an Euler JWT from `/v1/live/euler-token`; the Worker derives the creator username from the connected TikTok profile.
- `EulerLiveConnection` opens the short-lived WebSocket and normalizes supported chat, gift, like, join, share/follow, and question events for the monitor.
- `backend/song-request` handles song search/queue controls and can forward events through the Cloudflare relay. Its Node listener API remains a separate optional deployment.
- `backend/tiktok-live-listener` can run TikTokLiveJava on the server JVM and forward normalized event payloads to the Node relay. The Android app does not load TikTokLiveJava.
- TikTok account OAuth, event access, and RTMP publishing are separate capabilities. Login Kit alone does not grant production LIVE publishing or event permissions.

## Operator configuration and validation

Configure `EULER_API_KEY` as a Cloudflare Worker secret for the Android monitor's direct connection. For the optional Node sidecar, configure `TIKTOK_USERNAME`, `GEOZEN_LIVE_RELAY_URL`, and `GEOZEN_SONG_REQUEST_TOKEN` in the backend deployment. Confirm deployment health and permissions with the service operator; repository contents alone do not prove a Cloudflare Worker or backend deployment is active.

Validate the pinned library's event mappings and reconnection behavior against a real, authorized LIVE session. CI compilation is not proof of real event delivery, platform approval, or reliable Android background operation.

## Runtime and security notes

- TikTokLiveJava is an unofficial client for TikTok's internal Webcast service, not an official TikTok API.
- OAuth access/refresh tokens are not Webcast session cookies. Do not substitute one for the other.
- Never log Webcast cookies, signed URLs, access tokens, relay secrets, or stream keys.
