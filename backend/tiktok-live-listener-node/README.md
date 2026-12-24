# GEOZEN self-hosted TikTok LIVE listener

This service is launched by `backend/altare-start.sh` after the pinned `ttl-live` package is built under `vendor/tiktok-signer`.

- Requires Node.js 22+.
- Listens on port 8788 by default.
- Receives public TikTok LIVE events using the self-hosted signer.
- Forwards normalized events to the private GEOZEN Song Request service.
- Uses a bounded ordered relay queue with up to three delivery attempts and per-event IDs for backend deduplication.
- Does not publish host chat messages.

## Health

`GET /health` reports active sessions, connection state, wire-event activity, normalized event counts, relay queue metrics, and the latest connection/relay errors.

The health endpoint is diagnostic only. A successful process start is not proof that TikTok event frames are being received. Validate using an account that is actively broadcasting.

Do not expose the control port publicly. Internal endpoints require the shared GEOZEN backend bearer token.
