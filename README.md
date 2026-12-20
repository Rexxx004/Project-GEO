# GEOZEN — Live Streaming Studio (Web)

React + TypeScript + Vite rewrite of **Project-GEO** (GEOZEN Mobile Live Streaming Studio for TikTok workflows).

## Features
- **First-Launch Setup**: Indonesian / English language selection, TikTok browser OAuth launch, and device/browser permission guidance.
- **Studio (Home Dashboard)**: Live Control Center with title/description/game category notes, Output Preset live preview canvas, TikTok Event & Comment simulator, system status, and quick navigation.
- **Overlay Editor**: Preset grid with Template Library (6 built-in templates), create/rename/duplicate/delete presets, and a full-screen drag-and-drop canvas editor with snap-to-center guides, undo/redo, layer manager, and full element settings (`Screen Capture`, `Camera`, `Browser Source`, `Image / Logo`, `Text`, `Running Text`, `LIVE Alert`, `Music Widget`, `Background`).
- **Integrations**: GEOZEN LIVE Event Relay HTTPS endpoint configuration, provider cards (`TikTok LIVE Events`, `Saweria`, `Socialbus`, `Tako`), and Custom Webhook manager with browser-side `Test POST`.
- **Song Request (Music)**: Transport-agnostic command parser (`!play`, `!req`, `!request`, `!song`, `!skip`, `!next`, `!pause`, `!resume`, `!queue`, `!np`, `!clear`, `!help`), role permission simulator, local audio file playback, YouTube Music search launch, and queue rules.
- **Account Management**: TikTok OAuth connection workflow, official LIVE access links, and streaming method selector (`TikTok account` vs `Custom RTMP (fallback)`).
- **Settings & Performance**: Default canvas resolution dialog, Cloudflare HTTP throughput/ping test with recommendations, browser codec capability scanner (`MediaRecorder` / `WebCodecs`), live device runtime panel, video output compatibility warnings, Audio Mixer UI with microphone filter controls, and Support GEOZEN QRIS QR code viewer/download.
- **Floating LIVE Monitor**: Draggable floating bubble panel with optional Socket.IO relay client for live events and viewer/like stats.

## Development
```bash
npm install
npm run dev
```

## Build
```bash
npm run build
```

## Environment Variables
See `.env.example`. Set `VITE_GEOZEN_OAUTH_BASE_URL` if using a custom GEOZEN Cloudflare Worker OAuth endpoint.

## Notes
- Direct RTMP/RTMPS publishing and Android foreground services (`MediaProjection`, `RootEncoder`, `KeyStore`) cannot run natively inside a pure web browser.
- The reference backends in `backend/cloudflare-worker` and `backend/song-request` are preserved.
