# GEOZEN OAuth backend (Cloudflare Worker)

This is a deployable backend scaffold for TikTok Login Kit Android v2. It keeps the TikTok client secret and TikTok access/refresh tokens off the Android device.

## Endpoints

- `GET /health` — reports whether required bindings/secrets exist (never returns their values).
- `POST /v1/tiktok/oauth/exchange` — accepts `{ "code": "...", "codeVerifier": "..." }`, exchanges the authorization code with TikTok, retrieves the basic profile, encrypts the TikTok token payload, and returns a random GEOZEN session token.
- `GET /v1/tiktok/session` — validates the GEOZEN session, refreshes TikTok access tokens when near expiry, and returns the basic profile.
- `POST /v1/tiktok/logout` — revokes the GEOZEN session stored in D1.
- `POST /webhooks/tiktok` — validates TikTok's signed webhook delivery and records it in D1. This endpoint is not a TikTok LIVE chat/gift listener and does not by itself publish events to the GEOZEN floating monitor.

## Deploy

1. Install Node.js and Wrangler, then authenticate: `npx wrangler login`.
2. Create the D1 database: `npx wrangler d1 create geozen-oauth`.
3. Copy the returned database ID into `wrangler.toml`.
4. Apply the schema: `npx wrangler d1 execute geozen-oauth --remote --file=./schema.sql`.
5. Set Worker secrets (never commit their values):
   - `npx wrangler secret put EULER_API_KEY` — the private Euler Stream API key. Never add it to GitHub, Android BuildConfig, or the APK.
   - `npx wrangler secret put TIKTOK_CLIENT_SECRET`
   - `npx wrangler secret put TOKEN_ENCRYPTION_KEY` — generate 32 random bytes and base64-encode them; example: `openssl rand -base64 32`.
   - `npx wrangler secret put ANDROID_SHA256_CERT_FINGERPRINTS` — use the SHA-256 fingerprint printed by the GitHub Actions **Print Android signing fingerprints** step. The workflow caches the debug keystore so this fingerprint remains stable between builds.
6. In `wrangler.toml`, set non-secret vars:
   - `TIKTOK_CLIENT_KEY` — from TikTok Developer Portal.
   - `TIKTOK_REDIRECT_URI` — leave empty for the first deploy if you do not yet know the Worker hostname.
   - `ANDROID_PACKAGE_NAME` — already set to GEOZEN's package name.
7. Deploy once: `npx wrangler deploy`. Copy the assigned `https://YOUR-WORKER.workers.dev` hostname.
8. Set the exact redirect URI to `https://YOUR-WORKER.workers.dev/oauth/tiktok/callback` in both `wrangler.toml` (`TIKTOK_REDIRECT_URI`) and TikTok Developer Portal → Login Kit → Redirect URI. Deploy again.
9. Check `GET https://YOUR-WORKER.workers.dev/.well-known/assetlinks.json`; it must return the GEOZEN package and the SHA-256 fingerprint. Also check `GET /health`; `configured` must be true.
10. In GitHub repository Settings → Secrets and variables → Actions → Variables, add:
    - `TIKTOK_CLIENT_KEY`
    - `TIKTOK_REDIRECT_URI` (exactly the same URI)
    - `GEOZEN_OAUTH_BASE_URL` (Worker base URL, without a trailing slash)
    A new Actions build will then embed these public configuration values. Do not add the Client Secret to GitHub Actions variables or the Android app.

## Important integration notes

- TikTok Android Login Kit v2 returns an authorization code and PKCE verifier. The app must POST both to `/v1/tiktok/oauth/exchange`.
- The registered redirect URI must be an HTTPS Android App Link/Deep Link that the Android app receives. The exact host/path cannot be finalized until a Worker URL or custom domain is chosen and registered in TikTok.
- This Worker does not make TikTok LIVE publishing available. Login Kit's `user.info.basic` scope provides basic account profile access; the `user.info.profile` scope lets GEOZEN request the canonical `username` field (with `profile_deep_link` as a compatibility fallback) and automatically identify the connected account's LIVE username.
- TikTok LIVE Studio access, third-party streaming access (Streamlabs/SE.Live), and GEOZEN's own TikTok publishing permission are distinct.
- Tokens are encrypted with AES-GCM at rest; only a SHA-256 hash of the GEOZEN session token is stored in D1.
- This scaffold does not include a user-facing account recovery flow, multi-account support, billing, or automated LIVE-access verification. Add abuse controls/rate limits before public production launch.

## Local checks

`npx wrangler dev` starts a local Worker. Use Cloudflare's local D1 support and set local secrets through Wrangler's supported local secret workflow. Do not use production credentials in local tests.

## Android App Links association

The Worker serves `/.well-known/assetlinks.json` so Android can verify the HTTPS callback host. Configure the SHA-256 fingerprint for the exact signing certificate used by the APK:

`npx wrangler secret put ANDROID_SHA256_CERT_FINGERPRINTS`

Paste the fingerprint in Android App Links format (colon-separated SHA-256 hex). For a release build, use the release signing certificate; for the GitHub Actions debug APK, use its debug signing certificate. If both builds need to be tested, provide a comma-separated list of fingerprints.

The redirect URI should use the same Worker host, for example:
`https://YOUR-WORKER.workers.dev/oauth/tiktok/callback`

Register that exact HTTPS URI in TikTok Login Kit. Set the same exact string as the Worker variable `TIKTOK_REDIRECT_URI` and GitHub Actions repository variable `TIKTOK_REDIRECT_URI`. The Android manifest host/path are generated from that Gradle property. Android App Links verification also depends on the Worker returning the matching package name and certificate fingerprint.

## TikTok Developer Portal checklist

- Add the Android package `com.geozen.live` (the Gradle `applicationId` and manifest namespace used by this repository).
- Use the MD5 and SHA-256 signing fingerprints from the Actions `signingReport` output. The workflow caches the debug keystore to keep the debug signing certificate stable across builds.
- Add Login Kit and register the exact HTTPS App Link redirect URI.
- Add `user.info.profile` alongside `user.info.basic` in both Sandbox and Production as applicable, then apply the changes. The Worker requests `username` and uses `profile_deep_link` only as a fallback. If TikTok does not grant the scope or return a username, the Euler token endpoint returns a clear error instead of silently targeting an empty username.
- TikTok's current Android app registration may also request a Play Store listing URL. If GEOZEN is not yet published, check the portal's current testing/review requirements before expecting production approval.
- The Client Key is a public app identifier and is injected through a GitHub Actions repository variable. The Client Secret remains only in the Cloudflare Worker secret store.


## Cloudflare LIVE relay foundation

The Worker also exposes an account-isolated WebSocket relay at
`/v1/live/ws`. It validates the existing GEOZEN TikTok session, derives the
room identity from the authenticated TikTok `open_id`, and routes the
connection to one `GeozenLiveRoom` Durable Object for that account. Queue
snapshots are stored in Durable Object storage, and live events are broadcast
only to sockets in the same account room.

The Durable Object binding and first SQLite-class migration are declared in
`wrangler.toml`. Deploy the Worker from this directory with the existing
Wrangler workflow; Cloudflare applies the Durable Object class migration on
deployment. No new secret or new D1 database is required.

**Current integration status:** the Android floating monitor now uses a native
authenticated WebSocket connection to `GEOZEN_OAUTH_BASE_URL` at `/v1/live/ws`.
The legacy Render relay URL is no longer used by this monitor. The Node.js
listener still supplies upstream TikTok LIVE events through an optional,
authenticated bridge; configure its environment values and the Worker secret
before expecting real LIVE events. TikTok Login Kit basic profile access alone
does not grant TikTok LIVE event access.

### Direct Euler Stream WebSocket integration

The Worker exposes `POST /v1/live/euler-token`. It requires an existing GEOZEN bearer session, derives the linked TikTok username from the granted `user.info.profile` scope, looks up the Euler account ID, and requests a 5-minute JWT restricted to that creator and one WebSocket. The long-lived `EULER_API_KEY` is stored only as a Cloudflare Worker secret. The Android app can then connect directly to `wss://ws.eulerstream.com` with `uniqueId` and `jwtKey`; it must never contain the Euler API key.

Configure the secret with `npx wrangler secret put EULER_API_KEY` and redeploy. This endpoint only issues the short-lived credential; Android-side WebSocket connection, event normalization, reconnection, and end-to-end LIVE testing are separate implementation steps. If TikTok does not grant `user.info.profile` or return a usable profile link, the endpoint returns `tiktok_username_unavailable` rather than guessing the username.

### Optional Node.js listener bridge

The existing Node.js listener can forward event history, live stats, and queue
snapshots to the matching Cloudflare Durable Object. Configure these values in
the Node service environment:

- `GEOZEN_CLOUDFLARE_RELAY_URL` — Worker base URL, for example `https://YOUR-WORKER.workers.dev`.
- `GEOZEN_CLOUDFLARE_RELAY_SECRET` — a random secret of at least 32 characters.
- `GEOZEN_TIKTOK_OPEN_ID` — TikTok `open_id` belonging to the account monitored by this listener.

For host queue controls to update the Node listener's in-memory queue as well, set the Worker variable `NODE_CONTROL_URL` to the public base URL of that Node service (without a trailing slash). The Node endpoint `/internal/relay/command` validates the same shared secret and the configured `GEOZEN_TIKTOK_OPEN_ID` before applying `host_skip`, `host_clear`, or `host_delete`. This bridge is optional until the Node service has a reachable HTTPS endpoint.

Set the same secret in Cloudflare with `npx wrangler secret put RELAY_INGEST_SECRET`.
The Node listener sends authenticated POST requests to `/v1/internal/live/event`.
This bridge forwards event history, live stats, queue snapshots, song request
notifications, and song control notifications. It does not migrate TikTok's
upstream listener into Workers. When `NODE_CONTROL_URL` is configured, host
queue controls are forwarded back to the Node listener and its queue snapshot
is relayed back to Cloudflare. Without that optional URL, only the Cloudflare
room changes. Keep the Node listener available until the full round trip is
configured and tested.
<!-- Trigger Cloudflare deployment -->
