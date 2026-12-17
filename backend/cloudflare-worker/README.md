# GEOZEN OAuth backend (Cloudflare Worker)

This is a deployable backend scaffold for TikTok Login Kit Android v2. It keeps the TikTok client secret and TikTok access/refresh tokens off the Android device.

## Endpoints

- `GET /health` — reports whether required bindings/secrets exist (never returns their values).
- `POST /v1/tiktok/oauth/exchange` — accepts `{ "code": "...", "codeVerifier": "..." }`, exchanges the authorization code with TikTok, retrieves the basic profile, encrypts the TikTok token payload, and returns a random GEOZEN session token.
- `GET /v1/tiktok/session` — validates the GEOZEN session, refreshes TikTok access tokens when near expiry, and returns the basic profile.
- `POST /v1/tiktok/logout` — revokes the GEOZEN session stored in D1.

## Deploy

1. Install Node.js and Wrangler, then authenticate: `npx wrangler login`.
2. Create the D1 database: `npx wrangler d1 create geozen-oauth`.
3. Copy the returned database ID into `wrangler.toml`.
4. Apply the schema: `npx wrangler d1 execute geozen-oauth --remote --file=./schema.sql`.
5. Set secrets (never commit their values):
   - `npx wrangler secret put TIKTOK_CLIENT_SECRET`
   - `npx wrangler secret put TOKEN_ENCRYPTION_KEY` — generate 32 random bytes and base64-encode them; example: `openssl rand -base64 32`.
6. Set non-secret variables in Worker settings or Wrangler vars:
   - `TIKTOK_CLIENT_KEY`
   - `TIKTOK_REDIRECT_URI` — must exactly match the HTTPS redirect URI registered in TikTok Developer Portal and used by the Android SDK.
7. Deploy: `npx wrangler deploy`.
8. Check `GET https://YOUR-WORKER.workers.dev/health`; `configured` must be true.

## Important integration notes

- TikTok Android Login Kit v2 returns an authorization code and PKCE verifier. The app must POST both to `/v1/tiktok/oauth/exchange`.
- The registered redirect URI must be an HTTPS Android App Link/Deep Link that the Android app receives. The exact host/path cannot be finalized until a Worker URL or custom domain is chosen and registered in TikTok.
- This Worker does not make TikTok LIVE publishing available. Login Kit's `user.info.basic` scope is only authentication/basic profile access.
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
