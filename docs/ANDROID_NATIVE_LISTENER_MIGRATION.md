# GEOZEN self-hosted TikTok LIVE listener

## Current event path

The Android app does not connect to Euler Stream and does not embed listener secrets.

1. Android's LIVE Monitor authenticates with the GEOZEN TikTok session and calls the public Cloudflare Worker at `/api/live/connect`.
2. The Worker forwards the authenticated control request to the public Node service configured by `NODE_CONTROL_URL`.
3. The Node service validates the GEOZEN session, then calls the private self-hosted listener at `GEOZEN_LISTENER_CONTROL_URL` (normally `http://127.0.0.1:8788`).
4. The listener uses the pinned `ttl-live` package from `RemakeLive/tiktok-signer` to discover the active public LIVE room and receive TikTok Webcast events.
5. Normalized events are sent to the Node service's authenticated `/internal/native-event` endpoint.
6. Node publishes account-scoped events to the Cloudflare Durable Object relay; Android receives them over `/v1/live/ws`.

The listener process can be running while no LIVE room is connected. A successful process start is not proof that TikTok frames or events are arriving.

## Diagnostics

- `GET /health` on the private listener reports active sessions, connection errors, wire-event activity, event counts, and relay delivery metrics.
- The authenticated public route `GET /api/live/diagnostics` proxies only the signed-in account's listener session details to the Android LIVE Monitor.
- If the listener reports `connected` but `lastWireEventAt` is empty, it has not received an event frame from TikTok yet.
- If wire frames arrive but relay delivery fails, inspect `lastRelayError` and `relayFailureCount`.

## Required configuration

- **Cloudflare Worker `NODE_CONTROL_URL`:** public HTTPS URL of the Node backend. This is not the private listener port.
- **Cloudflare Worker secret `RELAY_INGEST_SECRET`:** shared with backend `GEOZEN_CLOUDFLARE_RELAY_SECRET`.
- **Backend `GEOZEN_SONG_REQUEST_TOKEN`:** random secret of at least 32 characters shared by Node and the private listener.
- **Backend `GEOZEN_OAUTH_BASE_URL`:** public Cloudflare Worker base URL used to validate the GEOZEN session.
- **Backend `GEOZEN_CLOUDFLARE_RELAY_URL`:** same Worker base URL for event ingestion.
- **Backend `GEOZEN_LISTENER_CONTROL_URL`:** private listener URL, normally `http://127.0.0.1:8788`.
- **Backend `GEOZEN_LIVE_RELAY_URL`:** private listener-to-Node URL, normally `http://127.0.0.1:<allocated-node-port>`.
- **Backend `GEOZEN_LISTENER_CONTROL_PORT`:** listener control port, default `8788`.

The Android build uses:
- `GEOZEN_OAUTH_BASE_URL`: public Cloudflare Worker URL.
- `GEOZEN_LIVE_RELAY_URL`: public HTTPS Node backend URL. If omitted, the app falls back to the Cloudflare Worker URL, which must have `NODE_CONTROL_URL` configured.

The same `GEOZEN_LIVE_RELAY_URL` name has intentionally different values in Android and backend runtime configuration: Android uses the public Node URL; the listener uses the private internal Node URL.

## Runtime and security notes

- `./.sandbox/start.sh` prepares the pinned signer and dependencies before starting both backend processes.
- Node.js 22 or newer is required by the self-hosted listener.
- The listener control port must remain private; its control endpoints require the shared backend bearer token.
- Do not put `GEOZEN_SONG_REQUEST_TOKEN` or `GEOZEN_CLOUDFLARE_RELAY_SECRET` in the Android APK.
- The self-hosted listener receives public LIVE events. It does not publish host chat; that requires a separate authenticated TikTok web session and a signed chat publisher.
- TikTok Login Kit identifies the account but does not grant LIVE publishing or event access. The listener's Webcast connection is an unofficial client and must be validated against an actively broadcasting account.
