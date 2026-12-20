# GEOZEN

GEOZEN is a live streaming studio rewritten as a React + Vite + TypeScript web application. It preserves the original Android studio workflow with an interactive overlay canvas editor, live control center, RTMP/RTMPS output configuration, audio mixer settings, song request queue with Audius search and local audio playback, floating monitor preview settings, and bilingual (Indonesian / English) theming.

## Features

- **Studio (Home Dashboard)**: Output preview monitor (with live browser `getDisplayMedia` screen capture preview when prepared), LIVE Control Center with session notes and searchable game/category selector, and event & comment simulator (12 event types + custom comment).
- **Overlay Editor**: Multi-preset management (create, rename, duplicate, delete, set active output, resize canvas), built-in template library, undo/redo history, interactive drag-to-move canvas, layer list (visibility, lock, reorder, duplicate, delete), and full element inspector for Screen Capture, Browser Source, Image/Logo, Text, Running Text, LIVE Alert, Music Widget, and Shape/Panel.
- **Output & Mixer**: RTMP/RTMPS URL and stream key validation (stored locally), video profile controls (orientation, quality preset, resolution, FPS, bitrate, codec, encoder), independent audio mixer levels, browser device capability report and upload speed test, and floating monitor bubble/popup appearance preview.
- **Song Request (Music)**: Command parser supporting `!play`, `!req`, `!request`, `!song`, `!skip`, `!next`, `!pause`, `!resume`, `!queue`, `!np`, `!clear`, and `!help`; Audius public catalog search and streaming playback; local audio file playback; queue rules and role simulation.
- **Account & LIVE Access**: Honest TikTok Login Kit, Euler Stream listener, and TikTok LIVE Center eligibility documentation matching the original repository.
- **Settings**: Indonesian / English language toggle, Dark / Light theme, selectable accent color (Amber, Blue, Violet, Emerald), browser capability status, scannable QRIS support section with PNG download, and local data reset.

## Browser Platform Limitations

- Browsers cannot publish raw RTMP/RTMPS streams directly or query Android thermal/battery temperature sensors. RTMP output configuration is validated and saved locally for companion/relay encoders.
- TikTok Login Kit OAuth and Euler Stream WebSocket require the companion backend endpoints configured via `VITE_GEOZEN_OAUTH_BASE_URL` and `VITE_TIKTOK_CLIENT_KEY` (see `TIKTOK_SETUP.md` and `backend/`).
- The original Android app's companion backend services remain in `backend/` for reference.

## Development

```bash
npm install
npm run dev
```

Build and typecheck:

```bash
npm run lint
npm run build
```
