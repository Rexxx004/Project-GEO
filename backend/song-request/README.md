# GEOZEN Song Request service

Node.js relay and song-request service:

- Authenticated server-to-server TikTok LIVE event ingestion from the JVM TikTokLiveJava sidecar in `backend/tiktok-live-listener`
- `!play` as the primary request command, with aliases `!req`, `!request`, `!lagu`, `!song`, and `!sr`
- Audius track search and stream URLs for tracks marked streamable
- FIFO queue, duplicate checks, and a 20-item limit
- Socket.IO queue broadcasts and host controls
- Realtime LIVE event relay: comments, gifts, follows, shares, joins, likes, viewer snapshots, questions, subscriptions, emotes, and social events
- Normalized event history (`GET /api/events`) plus `live_event` and `live_stats` Socket.IO broadcasts
- Bearer-token protected HTTP controls

## Run

Requires Node.js 20+.

```sh
cd backend/song-request
npm install
cp .env.example .env
# Configure the required environment values below, then:
npm start
```

Required configuration:
- `GEOZEN_SONG_REQUEST_TOKEN`: random secret of at least 32 characters. Keep it only in the backend environment.
- `GEOZEN_OAUTH_BASE_URL`: GEOZEN Cloudflare Worker base URL.
- `GEOZEN_CLOUDFLARE_RELAY_URL`: same Worker base URL; the backend appends `/v1/internal/live/event`.
- `GEOZEN_CLOUDFLARE_RELAY_SECRET`: must match the Worker secret binding `RELAY_INGEST_SECRET`; do not put it in the Android app.
- `GEOZEN_TIKTOK_OPEN_ID`: optional fallback Open ID; native event ingestion refreshes the active Open ID from the validated GEOZEN session.

Optional configuration:
- `GEOZEN_COMMAND_MODERATORS`: comma-separated TikTok usernames allowed to use host controls alongside the host and followers.
- `AUDIOUS_API_KEY`: optional Audius API key.
- `CORS_ORIGINS`: comma-separated browser origins, if a browser client is used.

This service is a persistent Node.js sidecar. A Cloudflare Worker alone does not run this long-lived TikTok listener. Keep the backend environment variables private; never commit `.env` or paste secrets into chat.

Use a random token of at least 32 characters. Do not commit `.env` or share the token in chat.

## HTTP API

Host-control routes require `Authorization: Bearer <GEOZEN_SONG_REQUEST_TOKEN>`. `POST /api/native-event` instead requires a valid GEOZEN TikTok session token, which the backend verifies against the OAuth Worker.

- `POST /internal/native-event` and `POST /internal/native-status` (private server-to-server TikTokLiveJava sidecar ingress; require the host token)
- `POST /api/native-event` (optional event ingress authenticated with a valid GEOZEN TikTok session)
- `GET /health` (listener and relay health)
- `GET /api/state` (includes latest event history and viewer/like stats)
- `GET /api/events?limit=50`
- `GET /api/search?q=<query>`
- `POST /api/request` with JSON `{"query":"song title","requester":"host"}`
- `POST /api/skip`
- `DELETE /api/queue/:id`
- `DELETE /api/queue`

Socket.IO clients authenticate with `auth: { token }`. The backend accepts the server host token for host tools, or a GEOZEN TikTok session token validated against `GEOZEN_OAUTH_BASE_URL` (`/v1/tiktok/session`) for Android clients. Set that URL to the Cloudflare Worker base URL. The OAuth session validation request is made server-to-server with a five-second timeout; invalid or expired sessions are rejected. The Android session token is never replaced by the server host token. Events: `queue_update`, `live_event`, `live_stats`, `song_request_accepted`, and `song_request_rejected`. Host events: `host_skip`, `host_delete`, and `host_clear`.

## Playback

The backend searches Audius tracks through the Audius API, filters out tracks that are not streamable or exceed the configured ten-minute limit, and returns the track metadata plus the Audius stream URL. The Android app consumes that URL with its internal AndroidX Media3 ExoPlayer; playback does not rely on YouTube Music Web. Availability depends on Audius track rights, streamability, and network access. This does not download tracks or bypass DRM.

The JVM sidecar runs TikTokLiveJava using the backend's `TIKTOK_USERNAME` environment variable and forwards normalized events to the private `/internal/native-event` endpoint with the host token. The Android app does not open a TikTok Webcast connection; its listener service polls `/health` so the app and floating monitor can show backend listener status. This event listener remains separate from the Android RTMP broadcast engine.

## TikTokLiveJava caveat

TikTokLiveJava is an MIT-licensed, unofficial reverse-engineered client for TikTok's internal Webcast service. It is not an official TikTok API; protocol changes may require library updates. The legacy Node.js TikTok connector is no longer used by this service.

## Server-side custom webhook delivery

Set `GEOZEN_WEBHOOKS_JSON` on the backend service to a JSON array. Each entry supports:
- `url`: required HTTPS endpoint.
- `secret`: optional signing secret. When present, GEOZEN sends an HMAC-SHA256 signature in `X-GEOZEN-Signature` as `sha256=<hex>`.
- `events`: optional array of normalized event types (for example `["gift","follow","comment"]`). Omit it or use `["*"]` to receive all event types.

Example (replace the URL and secret with values you control):
```json
[
  {
    "url": "https://example.com/geozen-events",
    "secret": "replace-with-a-long-random-secret",
    "events": ["gift", "follow", "comment"]
  }
]
```

Delivery is server-to-server, uses HTTPS only, does not follow redirects, times out after seven seconds, and retries once for transient failures. Non-2xx responses are not treated as successful delivery. Keep webhook secrets in backend environment variables; never put them in the Android APK. This backend configuration is separate from the app's local webhook test form.
