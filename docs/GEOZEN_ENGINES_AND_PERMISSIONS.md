# GEOZEN engines and Android permissions

## What runs where

| Engine | Role |
| --- | --- |
| Kotlin, Jetpack Compose, Material 3 | Android screens, LIVE controls, and the overlay editor. |
| Android `MediaProjection` | Captures the whole device display after the system consent prompt. “Game Capture” is not per-game capture; it is the same full-screen capture. |
| RootEncoder 2.7.0 | Combines the overlay view (`ViewSurfaceFilterRender`), audio sources, H.264/AAC encoding, and RTMP/RTMPS transport in `LiveBroadcastService`. The overlay view contains the MediaProjection-backed screen-capture layer. |
| Android microphone and `MixAudioSource` | Mixes microphone and supported internal playback audio into the broadcast. The microphone is optional at the platform level but currently required by GEOZEN before starting LIVE. |
| AndroidX Media3 ExoPlayer | Plays supported music stream URLs on-device; the backend currently supplies Audius search/stream results. |
| `OverlayCanvasRenderer` and Android `WebView` | Renders text, running text, images, visual LIVE alerts, music widgets, and HTTPS browser sources over the captured display. |
| Cloudflare Worker + D1 + Durable Objects | TikTok Login Kit OAuth/session handling and the authenticated per-account event/queue WebSocket relay. It does not run the upstream Euler listener and does not grant LIVE publishing or event access by itself. |
| Node.js/Express + Socket.IO | Song-request queue/search, session validation, host controls, per-account event history, and backend API. It starts/stops the private JVM listener for the signed-in TikTok account, then forwards normalized events to that account's Cloudflare room. |
| JVM TikTokLiveJava sidecar + Euler Stream WebSocket | Runs on the backend host, reads the private `EULER_API_KEY` from its backend environment, and connects to the authorized creator's LIVE event stream. Android never receives the Euler key or connects directly to Euler. TikTokLiveJava is an unofficial client for TikTok's internal Webcast service, not an official TikTok API. |
| OkHttp | Android HTTP calls and relay/WebSocket networking. |
| ZXing | QR-code generation for supported integration flows. |
| Android document picker | Lets the user select image files without broad media/storage access. |
| Android Keystore + local preferences/JSON | Protects configured RTMP stream keys and stores local UI/preset settings. |

## Feature support boundaries

- The editor supports presets/layers and the overlay renderer supports text, running text, browser, image/logo, visual LIVE alert, and music widget layers.
- Screen capture is always the full-frame video base. Legacy saved background layers are ignored because a full-screen background would obscure the game capture.
- Camera capture is not implemented. GEOZEN does not request `CAMERA`; old camera layers in saved presets are retained for compatibility but do not render.
- LIVE alert audio is not implemented; alerts are visual only.
- The floating panel can display relay events and control supported queue/audio actions. Sending a host comment to TikTok is not implemented; its draft control copies text instead.
- TikTok account login, the Android stream encoder, and the backend LIVE event listener are separate capabilities. TikTok sandbox OAuth does not provide production LIVE publishing or event permissions.

## Declared permissions and why they are used

| Android permission/access | Purpose |
| --- | --- |
| `INTERNET` | OAuth/session requests, relay/WebSocket communication, browser sources, music streams, and RTMP/RTMPS output. |
| `RECORD_AUDIO` | Microphone input during a broadcast. |
| `ACCESS_WIFI_STATE` | Displays Wi-Fi RSSI and link speed in the device network diagnostics screen. |
| `SYSTEM_ALERT_WINDOW` (special app access) | Shows the optional floating monitor bubble/panel over other apps. Requested only when enabling that feature. |
| `POST_NOTIFICATIONS` (Android 13+) | Makes the foreground-service notifications visible in the notification drawer. |
| `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MEDIA_PROJECTION` | Keeps screen capture/broadcast running as a foreground service while the user is streaming. |
| `FOREGROUND_SERVICE_MICROPHONE` | Declares microphone use by the foreground broadcast service on supported Android versions. |
| `FOREGROUND_SERVICE_SPECIAL_USE` | Declares the persistent floating monitor service. |

Screen capture uses Android's system `MediaProjection` consent dialog; it is not a manifest runtime permission. The floating panel needs the separate “Display over other apps” special access. Images use the system document picker. There is no `CAMERA`, contacts, location, or broad media-storage permission in the manifest.
