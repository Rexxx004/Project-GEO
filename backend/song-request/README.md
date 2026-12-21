# GEOZEN Song Request service

Node.js relay and song-request service:

- Optional authenticated server-to-server TikTok LIVE event ingestion from the JVM TikTokLiveJava sidecar in `backend/tiktok-live-listener`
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
- `GEOZEN_LIVE_RELAY_URL`: private URL used by the JVM listener to post normalized events back to Node. For Docker Compose it is `http://song-request:8787`; for the combined Render container it is `http://127.0.0.1:10000`. Separately, the GitHub Actions repository variable with the same name must be the public HTTPS Node backend URL embedded in the Android APK. Those values differ by runtime.
- `EULER_API_KEY`: Euler Stream API key, used only by the JVM listener container. Never expose it to Android, commit it, or paste it into chat.
- `GEOZEN_LISTENER_CONTROL_URL`: private URL used by the Node relay to control the JVM listener; for Docker Compose use `http://tiktok-live-listener:8788`.

`GEOZEN_TIKTOK_OPEN_ID` is optional and can pin this service to one TikTok account. If it is blank, the first authenticated GEOZEN app session attaches the backend to its account until the service restarts.

Optional configuration:
- `GEOZEN_COMMAND_MODERATORS`: comma-separated TikTok usernames allowed to use host controls alongside the host and followers.
- `AUDIOUS_API_KEY`: optional Audius API key.
- `CORS_ORIGINS`: comma-separated browser origins, if a browser client is used.

This service is a persistent Node.js sidecar. A Cloudflare Worker alone does not run this long-lived TikTok listener. Keep the backend environment variables private; never commit `.env` or paste secrets into chat.

Use a random token of at least 32 characters. Do not commit `.env` or share the token in chat.

## Container deployment

The Node service and JVM listener need a host that can run persistent containers (for example, a VPS or a container host). They cannot both run inside the Cloudflare Worker. The Compose file connects them over a private Docker network; expose the Node service publicly only through an HTTPS reverse proxy.

1. Copy `backend/song-request/.env.example` to `backend/song-request/.env` and fill in the required values. Use the same `GEOZEN_SONG_REQUEST_TOKEN` in both containers; `GEOZEN_CLOUDFLARE_RELAY_SECRET` must match the Cloudflare Worker `RELAY_INGEST_SECRET`.
2. Deploy the stack from the repository root:

   ```sh
   docker compose --env-file backend/song-request/.env -f backend/docker-compose.yml up -d --build
   ```

3. Configure the HTTPS reverse proxy to send the backend hostname to `127.0.0.1:8787`. Set the GitHub Actions variable `GEOZEN_LIVE_RELAY_URL` to that public HTTPS base URL. Keep `GEOZEN_OAUTH_BASE_URL` pointed at the Cloudflare Worker. For queue controls to sync back to the Node service, set the Worker variable `NODE_CONTROL_URL` to the same backend URL.
4. For the current combined Render deployment, configure the Render service with `EULER_API_KEY`, `GEOZEN_SONG_REQUEST_TOKEN`, `GEOZEN_OAUTH_BASE_URL`, `GEOZEN_CLOUDFLARE_RELAY_URL`, `GEOZEN_CLOUDFLARE_RELAY_SECRET`, `GEOZEN_LISTENER_CONTROL_URL=http://127.0.0.1:8788`, and `GEOZEN_LIVE_RELAY_URL=http://127.0.0.1:10000`. Keep the JVM control port private. The Android APK gets the **public** HTTPS Render service URL through the GitHub Actions repository variable `GEOZEN_LIVE_RELAY_URL`; it is not the same value as the JVM's internal URL.

5. In Cloudflare Worker settings, set the `RELAY_INGEST_SECRET` secret to the same value as backend `GEOZEN_CLOUDFLARE_RELAY_SECRET`, and set the `NODE_CONTROL_URL` variable to the public HTTPS Render service URL (without a trailing slash). Do not put `EULER_API_KEY` in the Worker: the Worker does not consume it.

The JVM listener reads `EULER_API_KEY` only from its backend environment and opens the Euler Stream WebSocket. Android asks Node to attach the current account using its GEOZEN session, then receives normalized events through the account-scoped Cloudflare Worker WebSocket relay. No Euler WebSocket URL or Euler API key is entered in the Android app.

For Docker Compose, the Java container uses `http://song-request:8787` internally. Its `GEOZEN_LIVE_RELAY_URL` is intentionally different from the public URL compiled into Android.

## HTTP API

Host-control routes require `Authorization: Bearer <GEOZEN_SONG_REQUEST_TOKEN>`. `POST /api/native-event` instead requires a valid GEOZEN TikTok session token, which the backend verifies against the OAuth Worker.

- `POST /internal/native-event` and `POST /internal/native-status` (private server-to-server TikTokLiveJava sidecar ingress; require the host token)
- `POST /api/session/attach` (validates the signed-in GEOZEN session and attaches the single-account event relay)
- `POST /api/live/connect` (validates the signed-in GEOZEN session and starts the Euler-backed listener for a TikTok username)
- `POST /api/live/disconnect` (stops the listener for the attached GEOZEN account)
- `POST /api/native-event` (optional event ingress authenticated with a valid GEOZEN TikTok session)
- `GET /health` (listener, account-link, and relay health)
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

The optional JVM sidecar runs TikTokLiveJava with Euler Stream WebSocket enabled and obtains its API key from the backend-only `EULER_API_KEY` environment variable. It can forward events with the attached account ID to `/internal/native-event`. Separately, the Android floating monitor can obtain a creator-scoped JWT from the Cloudflare Worker and connect directly to Euler Stream; its API key never enters the APK. Both event paths are separate from the Android RTMP broadcast engine.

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
