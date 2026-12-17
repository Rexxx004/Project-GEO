# GEOZEN — TikTok Login Kit setup

## Current state
The Android project is prepared for the integration workflow, but TikTok sign-in is not active yet. The app must not display a connected state until the official SDK callback succeeds and the backend confirms the account session.

Android package: `com.rexxx004.livecanvas`  
Minimum Android: API 26  
TikTok product: Login Kit (Android OpenSDK, current v2 flow)

## One-time developer setup required
1. Create/register GEOZEN in [TikTok for Developers](https://developers.tiktok.com/).
2. Add **Login Kit** under Products and enable the Android platform.
3. Register package name `com.rexxx004.livecanvas`.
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

## What is still needed before the button can actually sign in
- Developer-created TikTok app and approved Login Kit configuration.
- The real client key and exact registered redirect URI.
- A deployed HTTPS backend endpoint for authorization-code exchange and token refresh.
- Matching signing fingerprints for the installed build.

These values are intentionally not fabricated or hardcoded. Login Kit only authenticates the account; starting a LIVE from GEOZEN still requires a separate official TikTok LIVE publishing capability and account/app approval.
