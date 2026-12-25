# Altare App Hosting deployment notes

This repository now has the entrypoints needed for Altare App Hosting:

- Runtime: Node.js 22 or newer.
- Root directory: repository root.
- Build command: `npm run build`.
- Start command: `bash backend/altare-start.sh` (also declared by the root `Procfile` as `web`).
- The foreground process is the GEOZEN watchdog/supervisor. It starts Song Request on Altare's `PORT` and the private TikTok listener on `127.0.0.1:8788`.

## App environment variables

Set these as App Hosting variables/secrets; do not commit them:

- `GEOZEN_SONG_REQUEST_TOKEN`: random secret, at least 32 characters.
- `GEOZEN_OAUTH_BASE_URL`: public Cloudflare Worker URL.
- `GEOZEN_CLOUDFLARE_RELAY_URL`: same Cloudflare Worker URL.
- `GEOZEN_CLOUDFLARE_RELAY_SECRET`: same value as the Worker `RELAY_INGEST_SECRET`.
- `GEOZEN_LISTENER_MAX_CONCURRENT_LISTENERS`: set to a capacity supported by the plan and tested account quota; start conservatively.
- `GEOZEN_LISTENER_CONTROL_PORT`: optional; defaults to `8788`.

Do not set `PORT` manually; App Hosting supplies it. The launcher derives the private listener-to-Node URLs from that port. Port 8788 must not be exposed publicly.

## Cloudflare Worker

After a new App Hosting URL is available, set the Worker variable `NODE_CONTROL_URL` to that public HTTPS URL. Keep `RELAY_INGEST_SECRET` matched with `GEOZEN_CLOUDFLARE_RELAY_SECRET`.

The Android app uses `GEOZEN_LIVE_RELAY_URL` directly when that build value is an HTTPS URL; otherwise it falls back to `GEOZEN_OAUTH_BASE_URL` (the Worker). If the current APK has the old Sandbox URL baked into `GEOZEN_LIVE_RELAY_URL`, changing the Node host requires a new APK build. If that build value is blank and the Worker `NODE_CONTROL_URL` is updated, no APK rebuild is needed.

## Existing Sandbox warning

The current Sandbox launcher uses `nohup` and survives SSH/dashboard logout while the Sandbox remains running. A Sandbox stop/restart stops its processes, and Sandboxes do not provide systemd. App Hosting is the managed alternative for push-triggered deployments and managed processes.

Do not delete or replace the current Sandbox as part of this code change. The existing account has one occupied app slot; migration needs an explicit snapshot/rollback plan and user action after confirming the App Hosting plan and slot behavior.
