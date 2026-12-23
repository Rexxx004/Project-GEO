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
- This scaffold does not include a user-facing account recovery flow, billing, or automated TikTok LIVE-access verification. Add abuse controls, rate limits, monitoring, and privacy controls before public production launch.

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
- Add `user.info.profile` alongside `user.info.basic` in both Sandbox and Production as applicable, then apply the changes. The Worker requests `username` and uses `profile_deep_link` only as a fallback. If TikTok does not grant the scope or return a username, the backend cannot safely attach the Euler listener to the connected creator.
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

**Current integration status:** the Android floating monitor connects to the
account-isolated WebSocket at `GEOZEN_OAUTH_BASE_URL/v1/live/ws`. The Node.js
and JVM services provide the upstream TikTok LIVE listener and must be deployed
with the Worker relay secret before real LIVE events are available. TikTok
Login Kit profile access alone does not grant TikTok LIVE event access.

### Server-managed multi-account Euler LIVE listener

The Android app no longer opens an upstream Euler WebSocket directly. The supported product path is:

1. Android authenticates the current GEOZEN session with the Node service at `GEOZEN_LIVE_RELAY_URL`.
2. The Node service validates the bearer session against this Worker, derives the TikTok `open_id` and canonical username, and requests a listener session from the JVM service.
3. The JVM service creates one Euler-backed `TikTokLiveJava` client for that creator, using `EULER_API_KEY` held only in the backend environment.
4. The JVM worker sends normalized events to the Node service with the account ID and creator username. The Node service maintains account-scoped event history, statistics, song queues, and permissions.
5. The Node service forwards only that account's output to the Worker Durable Object. Android connects to `/v1/live/ws`, which is already partitioned by the authenticated TikTok `open_id`.

The Node and JVM services now keep independent listener sessions per TikTok account. Set `GEOZEN_EULER_MAX_CONCURRENT_LISTENERS` in the backend deployment to the simultaneous-creator capacity confirmed for the specific Euler subscription. The safe default is `1`; do not raise it based on guessed plan quotas. Capacity exhaustion returns `listener_capacity_reached` and does not silently replace another user's session.

For the backend deployment, configure `backend/song-request/.env` with:

- `GEOZEN_SONG_REQUEST_TOKEN` — random secret of at least 32 characters, shared only by the Node and JVM services.
- `GEOZEN_OAUTH_BASE_URL` — this Cloudflare Worker base URL, used by Node to validate GEOZEN sessions.
- `GEOZEN_CLOUDFLARE_RELAY_URL` — this Worker base URL, used to forward account-scoped output to the Durable Object relay.
- `GEOZEN_CLOUDFLARE_RELAY_SECRET` — at least 32 random characters; it must match the Worker secret `RELAY_INGEST_SECRET`.
- `EULER_API_KEY` — private Euler Stream API key, used only by the JVM listener container. Do not put it in the Android app or public Git repository.
Set `GEOZEN_EULER_MAX_CONCURRENT_LISTENERS=1` in `backend/.env` (the Compose interpolation file). Docker Compose passes it to both Node and JVM containers. Raise it only after the actual simultaneous-creator allowance for the Euler subscription has been verified.

Keep `GEOZEN_TIKTOK_OPEN_ID` unset for a public multi-user deployment. Setting it explicitly restricts the Node service to that one TikTok account and disables other accounts.

The Android build needs two distinct public service URLs in GitHub Actions → Variables:

- `GEOZEN_OAUTH_BASE_URL` — this Worker URL. Android uses it for TikTok session validation and `/v1/live/ws`.
- `GEOZEN_LIVE_RELAY_URL` — the public HTTPS base URL of the Node service. Android uses it for `/api/live/connect`, `/api/live/heartbeat`, and `/api/live/disconnect`.

Expose the Node service through a properly secured HTTPS reverse proxy or tunnel. Keep the JVM listener control port (`8788`) private to the internal Docker network. In `backend/docker-compose.yml`, both services receive the configured listener capacity; the JVM service applies it to concurrent upstream sessions.

For host queue controls sent through the Cloudflare Durable Object, set the Worker variable `NODE_CONTROL_URL` to the Node service's public HTTPS tunnel/reverse-proxy URL (without a trailing slash). Protect `/internal/relay/command` with the shared relay secret and do not expose it as an unauthenticated endpoint. The Worker uses `RELAY_INGEST_SECRET` for both authenticated event ingress and this reverse control path.

EulerStream's terms distinguish a product-integrated feature from exposing a raw or open-ended API feed. GEOZEN should expose only its own monitor, overlay, and song-request functionality, not an arbitrary Euler proxy or user-facing API passthrough. GEOZEN remains responsible for usage under its Euler account. Review the current subscription terms and contact EulerStream to confirm the concurrency allowance before public launch.

The legacy `/v1/live/euler-token` endpoint has been removed. Upstream Euler credentials and connections are handled by the private backend listener only.

<!-- Trigger Cloudflare deployment -->

## Euler OAuth for host chat

The existing TikTok Login Kit session remains the GEOZEN identity session. Euler OAuth is a separate, additional authorization used only for host chat publishing; it does not replace TikTok Login Kit or the existing Euler API-key listener.

Configure these Cloudflare Worker secrets/variables:

- `EULER_OAUTH_CLIENT_ID` — public OAuth client ID from Euler Dashboard → OAuth.
- `EULER_OAUTH_CLIENT_SECRET` — secret from that same Euler OAuth client; store as a Worker secret.
- `EULER_OAUTH_REDIRECT_URI` — exact HTTPS callback registered in Euler, ending in `/oauth/euler/callback`.

The callback URL is the Worker origin plus `/oauth/euler/callback`. Register the exact URL in the existing Euler OAuth client before starting authorization.

Authenticated GEOZEN sessions can start authorization with `POST /v1/euler/oauth/start`; the response contains an `authorizationUrl` for the Android app to open in the system browser. Euler returns to `GET /oauth/euler/callback`. GEOZEN verifies a one-time state stored against the current GEOZEN session, exchanges the code server-side, requires the `webcast:chat` scope, and stores Euler tokens encrypted in D1. The app can check `GET /v1/euler/oauth/status` using its existing GEOZEN bearer session. Tokens and client secrets are never returned to Android.

This adds the authorization and encrypted token-storage foundation only. The Node host-chat publisher must subsequently retrieve/use the authorized token through a private backend path and call Euler's documented room-chat route; do not expose OAuth tokens to the Android app. The existing listener/API-key configuration is unchanged.
