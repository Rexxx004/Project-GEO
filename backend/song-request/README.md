# GEOZEN Song Request service

Node.js sidecar implementing the first backend slice of the proposed architecture:

- TikTok LIVE chat listener (`tiktok-live-connector` 2.6.0)
- `!play` as the primary request command, with aliases `!req`, `!request`, `!lagu`, `!song`, and `!sr`
- YouTube search metadata via `yt-search` 2.13.1
- FIFO queue, duplicate checks, and a 20-item limit
- Socket.IO queue broadcasts and host controls
- Bearer-token protected HTTP controls

## Run

Requires Node.js 20+.

```sh
cd backend/song-request
npm install
cp .env.example .env
# Set TIKTOK_USERNAME and GEOZEN_SONG_REQUEST_TOKEN in .env
npm start
```

Use a random token of at least 32 characters. Do not commit `.env` or share the token in chat.

## HTTP API

All routes except `GET /health` require `Authorization: Bearer <GEOZEN_SONG_REQUEST_TOKEN>`.

- `GET /api/state`
- `GET /api/search?q=<query>`
- `POST /api/request` with JSON `{"query":"song title","requester":"host"}`
- `POST /api/skip`
- `DELETE /api/queue/:id`
- `DELETE /api/queue`

Socket.IO clients authenticate with `auth: { token }`. Events: `queue_update`, `song_request_accepted`, and `song_request_rejected`. Host events: `host_skip`, `host_delete`, and `host_clear`.

## Playback boundary

This service returns YouTube search metadata and video IDs. It does not extract audio URLs, download tracks, bypass DRM, or hide an embedded YouTube player. YouTube's embedded player must comply with its display and playback policies. An Android audio-only full-track player is a separate integration and requires a source/API that expressly permits that playback. Until that is integrated, this backend handles search and queue only; it does not claim YouTube tracks are already playing inside GEOZEN.

## TikTok connector caveat

`tiktok-live-connector` is an unofficial reverse-engineered client, not an official TikTok API. TikTok protocol changes can break it. The package is AGPL-3.0-only; review its license obligations before distributing a combined derivative service.
