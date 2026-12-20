# GEOZEN

GEOZEN is an Android game-streaming studio. It captures the device display, composites editable overlays, mixes audio, and sends a configured RTMP/RTMPS stream. TikTok Login Kit authenticates a profile; it does not grant LIVE publishing or event-listener access.

- [Engines, feature support, and Android permissions](docs/GEOZEN_ENGINES_AND_PERMISSIONS.md)
- [TikTok setup and access constraints](TIKTOK_SETUP.md)
- [Song request relay](backend/song-request/README.md)

## Build and test

Run the Android unit tests and build a debug APK with the Gradle wrapper:

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
