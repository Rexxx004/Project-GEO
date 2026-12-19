# GEOZEN TikTok LIVE Listener Migration

Target engine: `jwdeveloper/TikTokLiveJava` (MIT, version `1.13.1-Release`).

## User-selected migration rule

TikTokLiveJava is the replacement for the legacy `tiktok-live-connector` listener. Do not keep both as permanent event collectors. The Node.js song-request backend may remain for queue/search/control services, but it must no longer own a second TikTok Webcast connection after parity is proven.

## Current implementation on this branch

- Added the JitPack TikTokLiveJava client dependency to the Android app.
- Added `TikTokLiveListenerService`, an Android foreground service that connects using the creator's public LIVE username.
- Added normalized GEOZEN broadcasts for comments, gifts, gift combos, follows, shares, joins, likes, room statistics and connection state.
- Added a Settings control to save the public LIVE username and start/stop the native listener.
- Routed native broadcasts into the existing Floating LIVE Monitor event handler.

## Remaining migration work

1. Verify the exact event model mappings against the pinned library version, especially gift names, gift combo completion, likes, room statistics, questions, subscriptions and user role/follower metadata.
2. Move song-request command handling to the native event pipeline while preserving the current host/moderator/follower permissions and queue behavior.
3. Keep the Node.js queue/search service, but remove its TikTok Webcast listener, `tiktok-live-connector` dependency, and listener-only environment configuration after command/event parity is implemented.
4. Ensure local overlays and monitor receive native events even when Cloudflare relay is unavailable. Relay may remain optional for remote integrations.
5. Add automated adapter tests for event normalization, command permissions, reconnect and LIVE end.
6. Test on a real Android 14 device during a TikTok LIVE session, including sustained operation and screen-off/background behavior.

## Runtime and security notes

- TikTokLiveJava connects to TikTok's internal Webcast service using the public creator username. It is an unofficial reverse-engineered client, not an official TikTok API.
- TikTok OAuth access tokens are not Webcast session cookies. Do not substitute one for the other.
- Never log Webcast cookies, signed URLs, access tokens, relay secrets or stream keys.
- The library's own reconnect option is enabled, but real-world reconnect behavior still requires device testing.
- CI compilation alone does not establish that live event delivery or Android background operation works.
