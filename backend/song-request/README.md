# GEOZEN LIVE backend

This directory contains the persistent Node.js Song Request relay and the self-hosted TikTok LIVE event listener used by the current GEOZEN Android app.

## Current runtime

- Node.js 22 or newer.
- Song Request and account-scoped Socket.IO relay: `backend/song-request` (default port 8787).
- Self-hosted TikTok LIVE event listener: `backend/tiktok-live-listener-node` (control port 8788).
- The listener uses the pinned `ttl-live` package from `RemakeLive/tiktok-signer`; it does not require an Euler API key.
- Cloudflare Worker remains the OAuth/session-validation and secure event-relay edge. It does not run the long-lived TikTok listener.

The old Java listener in `backend/tiktok-live-listener` is retained as a rollback reference only. The current `backend/altare-start.sh` does not start it.

## Required environment

Copy `.env.example` to `.env` and set:

- `GEOZEN_SONG_REQUEST_TOKEN`: random secret of at least 32 characters. Keep it private.
- `GEOZEN_OAUTH_BASE_URL`: Cloudflare Worker base URL used to validate GEOZEN TikTok sessions.
- `GEOZEN_CLOUDFLARE_RELAY_URL`: Cloudflare Worker base URL; the Node relay appends the internal event path.
- `GEOZEN_CLOUDFLARE_RELAY_SECRET`: must match the Worker secret `RELAY_INGEST_SECRET`.
- `GEOZEN_LISTENER_MAX_CONCURRENT_LISTENERS`: defaults to 1.
- `GEOZEN_LISTENER_CONTROL_PORT`: defaults to 8788.
- `GEOZEN_LIVE_RELAY_URL`: private URL from the listener to the local Song Request service. On the combined Altare host this is normally `http://127.0.0.1:8787`.

Optional:

- `GEOZEN_TIKTOK_OPEN_ID`: restrict this deployment to one TikTok account; leave blank for account-scoped sessions.
- `GEOZEN_COMMAND_MODERATORS`: comma-separated moderator usernames.
- `AUDIOUS_API_KEY`: optional Audius API key.
- `CORS_ORIGINS`: comma-separated browser origins.

Do not paste tokens, OAuth credentials, or TikTok cookies into chat or commit them to the repository.

## Start on Altare

The launcher reads `backend/song-request/.env`, validates Node.js 22+, starts the Song Request service on port 8787 and the self-hosted listener on port 8788, and stops both if either process exits.

From the repository root:

```sh
bash backend/altare-start.sh
```

## Docker Compose

Docker Compose now uses the same self-hosted Node listener, not the legacy Java/Euler container. From the repository root:

```sh
docker compose --env-file backend/song-request/.env -f backend/docker-compose.yml up -d --build
```

The Node listener image builds the pinned `ttl-live` signer during the Docker build. Compose connects the listener to the Song Request service over the private Docker network and keeps both control ports private except the Song Request service bound to localhost for an HTTPS reverse proxy.

The signer package must already be prepared at:

```
vendor/tiktok-signer/packages/tiktok-live/dist/index.js
```

The Altare bootstrap/deploy process is responsible for fetching the pinned signer source and building it before running the launcher. Check `/health` on the listener control port from inside the host to verify process state. A healthy port only confirms the service started; it does not prove TikTok events are arriving.

## Event path and diagnostics

```
TikTok LIVE public room
  -> ttl-live self-hosted listener (:8788)
  -> ordered bounded relay queue (retry up to 3 times)
  -> Song Request backend (:8787)
  -> account-scoped Cloudflare relay / Socket.IO
  -> GEOZEN Android Floating LIVE Monitor
```

The listener health response reports connection state, last wire event, last normalized event, per-type event counts, relay queue depth, successful relays, retries/failures, and the latest error. Event delivery uses stable event IDs; the backend deduplicates retried event submissions so a temporary timeout does not create duplicate chat/gift/command events.

Use a real TikTok LIVE session to validate comment, gift, like, follow/share, viewer snapshots, and the session reset. CI tests cover syntax, queue ordering/retries, account attachment, and mocked event relay behavior; CI cannot prove TikTok's live WebSocket is accepting the current signer.

## Host chat limitation

The self-hosted `ttl-live` integration receives public LIVE events. It does not publish host chat messages. The `/api/live/send-chat` route therefore returns an explicit unsupported/not-configured response rather than pretending a message was sent. TikTok Login Kit validates profile identity; it does not provide a chat-publishing credential. A separate supported publishing integration and its authentication flow are still required.

## Song Request playback

Song Request currently searches streamable Audius tracks and plays supported stream URLs inside AndroidX Media3 ExoPlayer. It does not open the YouTube Music website. Availability depends on the catalog and the track's streamability. The Android app also supports local audio files. The current catalog is not a complete YouTube Music replacement.

## HTTP endpoints

Host-control routes require `Authorization: Bearer <GEOZEN_SONG_REQUEST_TOKEN>`.

- `GET /health`
- `POST /api/session/attach`
- `POST /api/live/connect`
- `POST /api/live/heartbeat`
- `POST /api/live/disconnect`
- `POST /api/live/send-chat` (currently unsupported by the self-hosted receiver)
- `GET /api/state`
- `GET /api/events?limit=50`
- `GET /api/search?q=<query>`
- `POST /api/request`
- `POST /api/skip`
- `DELETE /api/queue` and `DELETE /api/queue/:id`

Private listener ingress routes include `/internal/native-event`, `/internal/native-status`, and `/internal/relay/command`. Do not expose the listener control port publicly.
