# GEOZEN Song Request service

Node.js sidecar implementing the first backend slice of the proposed architecture:

- TikTok LIVE chat listener (`tiktok-live-connector` 2.6.0)
- `!play` as the primary request command, with aliases `!req`, `!request`, `!lagu`, `!song`, and `!sr`
- YouTube search metadata via `yt-search` 2.13.1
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
# Set TIKTOK_USERNAME, GEOZEN_SONG_REQUEST_TOKEN, and GEOZEN_OAUTH_BASE_URL in .env
npm start
```

Use a random token of at least 32 characters. Do not commit `.env` or share the token in chat.

## HTTP API

All routes except `GET /health` require `Authorization: Bearer <GEOZEN_SONG_REQUEST_TOKEN>`.

- `GET /api/state` (includes latest event history and viewer/like stats)
- `GET /api/events?limit=50`
- `GET /api/search?q=<query>`
- `POST /api/request` with JSON `{"query":"song title","requester":"host"}`
- `POST /api/skip`
- `DELETE /api/queue/:id`
- `DELETE /api/queue`

Socket.IO clients authenticate with `auth: { token }`. The backend accepts the server host token for host tools, or a GEOZEN TikTok session token validated against `GEOZEN_OAUTH_BASE_URL` (`/v1/tiktok/session`) for Android clients. Set that URL to the Cloudflare Worker base URL. The OAuth session validation request is made server-to-server with a five-second timeout; invalid or expired sessions are rejected. The Android session token is never replaced by the server host token. Events: `queue_update`, `live_event`, `live_stats`, `song_request_accepted`, and `song_request_rejected`. Host events: `host_skip`, `host_delete`, and `host_clear`.

## Playback boundary

The LIVE event relay uses `tiktok-live-connector` to observe public LIVE room events for the configured `TIKTOK_USERNAME`; it does not yet derive that username from GEOZEN TikTok OAuth. Viewer counts come from room-user snapshots, not member-join counts. This unofficial connector is subject to protocol changes and events may be absent in some rooms. Sending chat messages is not implemented in this service.\n\nThis service returns YouTube search metadata and video IDs. It does not extract audio URLs, download tracks, bypass DRM, or hide an embedded YouTube player. YouTube's embedded player must comply with its display and playback policies. An Android audio-only full-track player is a separate integration and requires a source/API that expressly permits that playback. Until that is integrated, this backend handles search and queue only; it does not claim YouTube tracks are already playing inside GEOZEN.

## TikTok connector caveat

`tiktok-live-connector` is an unofficial reverse-engineered client, not an official TikTok API. TikTok protocol changes can break it. The package is AGPL-3.0-only; review its license obligations before distributing a combined derivative service.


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
