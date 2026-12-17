# TikTok integration setup — LiveCanvas Studio

## What can be tested now
The current APK is a studio UI prototype. It does not yet authenticate with TikTok or publish a LIVE stream. Do not enter a TikTok password into LiveCanvas; authentication must happen on TikTok's own authorization screen.

## Android app identity
- Android package: `com.rexxx004.livecanvas`
- Minimum Android: API 26
- TikTok product to add: Login Kit

## Required TikTok Developer Portal setup
1. Sign in at https://developers.tiktok.com/ and create an app for Android.
2. Add the Login Kit product to the app.
3. Register the Android package name exactly as `com.rexxx004.livecanvas`.
4. Register the HTTPS redirect URI that will be implemented by the app/backend.
5. Configure the Android signing certificate fingerprint required by the portal. The fingerprint must match the APK you install. A debug APK and a release APK can have different signing certificates.
6. Request only the scopes the app actually needs. Basic profile access is `user.info.basic`; extra scopes require TikTok review/approval.

## Security requirements
- Never commit the TikTok client secret, access token, or refresh token to this repository.
- Never put the client secret in the Android APK.
- The Android app uses TikTok Login Kit / OAuth with PKCE and receives an authorization code.
- Send the authorization code and PKCE verifier to a trusted HTTPS backend. Exchange the code and store/refresh tokens server-side.
- Validate the OAuth state and the redirect URI. Do not collect TikTok passwords inside this app.

## LIVE publishing
TikTok Login Kit does not itself grant permission to start a LIVE. Direct in-app LIVE publishing requires an official TikTok-supported LIVE integration and the relevant account/app permissions. Until that is available, keep a clearly labelled RTMP/manual fallback only where TikTok has enabled stream-key access for the account. Never claim LIVE is connected just because login succeeded.

## Next implementation gates
1. Add a demo session so the editor can be tested without TikTok credentials.
2. Integrate the current TikTok Android Login Kit SDK and callback using the registered client key and redirect URI.
3. Add a backend endpoint for code exchange and token refresh.
4. Verify the granted scopes and display the connected account status.
5. Implement a LIVE transport only after TikTok confirms the required API/permission for this app.
