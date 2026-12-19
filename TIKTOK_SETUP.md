# GEOZEN — TikTok Login Kit setup

## Current state
The Android Login Kit flow and backend session integration are implemented in this repository. A connected state is shown only after the SDK callback succeeds and the backend confirms the account session. Deployment and TikTok Developer Portal status are managed outside this checkout.

Android package: `com.geozen.live`  
Minimum Android: API 26  
TikTok product: Login Kit (Android OpenSDK, current v2 flow)

## One-time developer setup required
1. Create/register GEOZEN in [TikTok for Developers](https://developers.tiktok.com/).
2. Add **Login Kit** under Products and enable the Android platform.
3. Register package name `com.geozen.live`.
4. Register the app signing certificate fingerprints. TikTok's Android quickstart currently asks for MD5 and SHA-256. Debug and release signatures differ; use the signature of the APK being tested.
5. Register an HTTPS redirect URI / Android App Link that GEOZEN and its backend will both use.
6. Request only `user.info.basic` initially. Additional scopes require approval.

## Android SDK flow
Use TikTok's current Android OpenSDK / Login Kit instructions:
- [Android Quickstart](https://developers.tiktok.com/docs/en/mobile-sdk-android-quickstart)
- [Login Kit Android integration](https://developers.tiktok.com/docs/en/login-kit-android-quickstart-v2)

The current documented Kotlin flow creates `AuthApi`, creates an `AuthRequest` with the developer `clientKey`, `scope=user.info.basic`, registered HTTPS `redirectUri`, and a PKCE `codeVerifier`, then calls `authorize()`. The callback activity must match the registered redirect URI and parse the response with `getAuthResponseFromIntent`.

## Backend requirements
The Android app sends the authorization code and PKCE verifier to a trusted HTTPS backend. The backend validates the flow, exchanges the code, stores access/refresh tokens securely, refreshes tokens when required, and returns only the app session data needed by GEOZEN.

Never:
- Put TikTok `client_secret`, access tokens, or refresh tokens in the APK or Git repository.
- Ask users to type their TikTok password into GEOZEN.
- Treat a successful Login Kit sign-in as LIVE publishing permission.

## Android Login Kit implementation status

The Android app now has the Login Kit v2 client flow wired:
- Generates a PKCE code verifier with TikTok's SDK.
- Starts authorization through the installed TikTok app.
- Receives the HTTPS App Link callback in `MainActivity`.
- Sends the authorization code + verifier to the GEOZEN Worker backend.
- Stores only the opaque GEOZEN session token encrypted with Android Keystore.
- Revalidates the session with the backend on app start and can revoke it on logout.

The login button stays disabled until all three public build settings are supplied:
- `TIKTOK_CLIENT_KEY`
- `TIKTOK_REDIRECT_URI`
- `GEOZEN_OAUTH_BASE_URL`

Set these as GitHub repository **Actions Variables** (not secrets) under Settings → Secrets and variables → Actions → Variables. The workflow injects them into the APK. Do not place the TikTok Client Secret in GitHub Actions or Android; it belongs only in the Cloudflare Worker secret store.

The Worker source and Android integration are present. This checkout cannot establish whether a given Worker deployment, D1 database, or Developer Portal configuration is currently active; use the configured Cloudflare hostname and the account's deployment dashboard to verify those. Follow `backend/cloudflare-worker/README.md` for the expected bindings, secrets, redirect URI, and App Links configuration.

End-to-end TikTok login still depends on the Developer Portal app registration, Login Kit approval/configuration, redirect URI, signing fingerprint registration, and a reachable Worker deployment. A green Android build alone does not mean TikTok OAuth is live.

These values are intentionally not fabricated or hardcoded. Login Kit only authenticates the account; starting a LIVE from GEOZEN still requires a separate official TikTok LIVE publishing capability and account/app approval.

## TikTok LIVE account eligibility — important distinction

Login Kit authenticates a TikTok user; it does not expose whether that user's account is eligible to start a LIVE. GEOZEN must not infer LIVE eligibility from a successful login, basic profile data, or granted Login Kit scopes.

TikTok's public Help Center says only eligible creators can go LIVE. If a creator believes they meet the requirements but still cannot start a LIVE, TikTok directs them to report the issue in the TikTok app:
1. Profile
2. Menu
3. Settings and privacy
4. Report a problem
5. Select the LIVE-related topic and follow TikTok's instructions.

Official guidance: https://support.tiktok.com/id/live-gifts-wallet/tiktok-live/issues-with-tiktok-live

GEOZEN's LIVE Access screen therefore reports **Not verified** unless a supported official signal exists. It can open TikTok and the official help page and explain the in-app report route. It must not label an account as denied/ineligible without evidence, submit a fabricated request, or show a fake application tracking status.

This is separate from TikTok for Developers app review. Developer app review controls whether GEOZEN itself can use approved developer products/scopes; it does not grant a user's TikTok account permission to go LIVE. TikTok documents app review status in the Developer Portal (Draft, In review, Live, Not approved): https://developers.tiktok.com/docs/en/getting-started-faq

## LIVE access application routes in GEOZEN

The LIVE Access screen separates two different permissions:

1. **TikTok LIVE Studio access** — on a supported desktop computer, sign in to TikTok LIVE Studio with the intended account, open **Your LIVE access**, and follow the account-specific **Get access** or **Apply** option. TikTok says applications through another streaming platform may take several days to review and approval notifications appear in the TikTok app.
2. **Third-party streaming access** — a separate TikTok approval for using an external streaming product. StreamElements SE.Live keeps TikTok visible as an output before access; connecting the account can fast-track review, and the output can be enabled there after TikTok grants access. Streamlabs Desktop has a TikTok destination and an Apply for access flow; TikTok makes the approval decision.

References:
- TikTok LIVE Studio access workflow: https://www.tiktok.com/live/studio/help/article/Before-you-go-LIVE/Apply-for-LIVE-access
- StreamElements SE.Live guide: https://support.streamelements.com/hc/en-us/articles/18771457842066-SE-Live-The-Complete-Guide-Setup-Features-Multistreaming-Troubleshooting
- Streamlabs TikTok streaming: https://streamlabs.com/platforms/tiktok

GEOZEN stores the user's self-reported application note locally (`not_started`, `submitted`, or `approved_reported`) so the user can track what they have done. These values are not read from TikTok and must be labelled as user-reported, not verified. Do not use them to enable GEOZEN's TikTok output.

Important platform constraints:
- SE.Live is an OBS desktop plugin, not an Android app.
- LIVE Studio access does not automatically grant third-party streaming access.
- Third-party streaming approval does not automatically grant GEOZEN permission or a working publishing connection.
- GEOZEN's own TikTok publishing output remains disabled until a supported official integration/authorization path is implemented and confirmed.


## Backend scaffold added

A Cloudflare Worker + D1 backend scaffold now lives in `backend/cloudflare-worker/`.

It includes:
- `POST /v1/tiktok/oauth/exchange` for server-side authorization-code exchange using PKCE.
- AES-GCM encryption for TikTok access/refresh token payloads at rest.
- D1-backed opaque GEOZEN sessions; only a SHA-256 session-token hash is stored.
- `GET /v1/tiktok/session` for session/profile checks and token refresh.
- `POST /v1/tiktok/logout` to revoke a GEOZEN session.
- Deployment and secret setup steps in the backend README.

The Android app is wired to this Worker API, but the live deployment state must be verified in the Cloudflare account. Deployment requires a Cloudflare Worker and D1 database, a Worker URL/custom domain, TikTok Client Key/Secret, a registered HTTPS App Link, and Android signing fingerprints. Never commit the TikTok Client Secret or token-encryption key.

## LIVE access routes — actual desktop application actions

GEOZEN now opens the official download/install destinations and explains the actual in-app actions for all three routes:
- TikTok LIVE Studio: install/open the desktop app, sign in with the same TikTok account, then use **Your LIVE access** and the account's available **Get access / Apply** action.
- Streamlabs Desktop: install/open the Windows desktop app, sign in with TikTok, choose TikTok as the destination, then use **Apply for TikTok Live Permission** when offered.
- StreamElements SE.Live: install the OBS plugin on a supported desktop, open Multistreaming, connect the TikTok output, and complete the account connection/review flow.

These are not public web forms that GEOZEN can submit on a user's behalf. The Streamlabs apply action is inside Streamlabs Desktop; SE.Live's connection/review path is inside OBS with the SE.Live plugin. GEOZEN Android cannot invoke their private desktop UI or fabricate a submission. The buttons now go to the official app download/setup destinations rather than only to a generic landing/help domain.
