# GEOZEN TikTok LIVE event architecture

## Current supported path

The Android app does not connect directly to Euler Stream. The upstream listener is managed by the private backend:

1. Android uses the authenticated GEOZEN session and calls the Node backend at the public HTTPS `GEOZEN_LIVE_RELAY_URL` to request listener attachment.
2. The Node service validates the session with the Cloudflare Worker, obtains the TikTok `open_id` and canonical username, then calls the private JVM listener control endpoint.
3. The JVM service starts a creator-scoped TikTokLiveJava client and enables Euler Stream WebSocket using `EULER_API_KEY` from the backend environment.
4. The JVM service posts normalized events to the Node service. The Node service stores account-scoped state and forwards events to the Cloudflare Durable Object relay.
5. Android connects to `GEOZEN_OAUTH_BASE_URL/v1/live/ws`. The Worker routes the WebSocket to the room derived from the authenticated TikTok `open_id`.

The Cloudflare Worker is the OAuth/session and account-isolated relay layer. It does not run the Euler listener and does not use `EULER_API_KEY`.

## Required configuration

- **Cloudflare Worker secret `RELAY_INGEST_SECRET`:** shared with backend `GEOZEN_CLOUDFLARE_RELAY_SECRET`. This authenticates Node-to-Worker event ingestion and the reverse host-control bridge.
- **Cloudflare Worker variable `NODE_CONTROL_URL`:** public HTTPS URL of the Node backend, without a trailing slash.
- **Backend `EULER_API_KEY`:** Euler Stream API key. Set it in the backend host environment (for the current combined Render container, the Render service environment). Do not store it only in Cloudflare and do not embed it in Android.
- **Backend `GEOZEN_SONG_REQUEST_TOKEN`:** random secret of at least 32 characters shared by the Node and JVM processes.
- **Backend `GEOZEN_OAUTH_BASE_URL`:** Cloudflare Worker base URL.
- **Backend `GEOZEN_CLOUDFLARE_RELAY_URL`:** same Worker base URL.
- **Backend `GEOZEN_LISTENER_CONTROL_URL`:** private JVM control URL. In the current combined Render container use `http://127.0.0.1:8788`; Docker Compose uses `http://tiktok-live-listener:8788`.
- **Backend `GEOZEN_LIVE_RELAY_URL`:** internal JVM-to-Node URL. In the current combined Render container use `http://127.0.0.1:10000`; Docker Compose overrides it to `http://song-request:8787`.
- **Backend `GEOZEN_EULER_MAX_CONCURRENT_LISTENERS`:** keep at `1` until the Euler subscription's simultaneous-creator allowance is confirmed.

The Android APK requires two separate GitHub Actions repository variables:

- `GEOZEN_OAUTH_BASE_URL`: public Cloudflare Worker base URL; Android derives the `wss://.../v1/live/ws` relay URL from it.
- `GEOZEN_LIVE_RELAY_URL`: public HTTPS Node backend base URL; Android uses it for `/api/live/connect`, `/api/live/heartbeat`, and `/api/live/disconnect`.

The Android and backend runtime values named `GEOZEN_LIVE_RELAY_URL` are intentionally different: the APK uses the public URL, while the JVM process uses the private internal Node URL.

## Runtime and security notes

- Never put `EULER_API_KEY`, `GEOZEN_SONG_REQUEST_TOKEN`, or `GEOZEN_CLOUDFLARE_RELAY_SECRET` in the Android APK.
- The Worker secret `RELAY_INGEST_SECRET` must match the backend value `GEOZEN_CLOUDFLARE_RELAY_SECRET`; it is not the Euler API key.
- Euler API keys are managed in the Euler account and consumed by the backend JVM listener. The app has no user-facing WebSocket URL or API-key field.
- TikTok Login Kit profile access identifies the account but does not grant TikTok LIVE publishing or event access.
- TikTokLiveJava is an unofficial client for TikTok's internal Webcast service, not an official TikTok API. Validate event mappings, account scope, reconnect behavior, and Euler subscription concurrency before public release.
