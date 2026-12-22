import java.net.URI
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Read only public Android build settings from Gradle properties (-P...) or optional root .env.
// Backend-only secrets (EULER_API_KEY, GEOZEN_SONG_REQUEST_TOKEN, GEOZEN_CLOUDFLARE_RELAY_SECRET,
// TIKTOK_CLIENT_SECRET) are intentionally never exposed to BuildConfig.
val rootDotEnv = Properties().apply {
    val envFile = rootProject.file(".env")
    if (envFile.isFile) {
        envFile.inputStream().use(::load)
    }
}

fun publicBuildSetting(name: String): String =
    providers.gradleProperty(name).orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: rootDotEnv.getProperty(name)?.trim()?.takeIf { it.isNotEmpty() }
        ?: ""

val tiktokClientKey = publicBuildSetting("TIKTOK_CLIENT_KEY")
val tiktokRedirectUri = publicBuildSetting("TIKTOK_REDIRECT_URI")
val geozenOauthBaseUrl = publicBuildSetting("GEOZEN_OAUTH_BASE_URL")
val geozenLiveRelayUrl = publicBuildSetting("GEOZEN_LIVE_RELAY_URL")
val parsedRedirect = runCatching { URI(tiktokRedirectUri) }.getOrNull()
val redirectHost = parsedRedirect?.host?.takeIf { it.isNotBlank() } ?: "geozen.invalid"
val redirectPath = parsedRedirect?.rawPath?.takeIf { it.isNotBlank() } ?: "/oauth/tiktok/callback"
fun String.asBuildConfigLiteral(): String = "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.geozen.live"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.geozen.live"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        manifestPlaceholders["tiktokRedirectHost"] = redirectHost
        manifestPlaceholders["tiktokRedirectPath"] = redirectPath
        buildConfigField("String", "TIKTOK_CLIENT_KEY", tiktokClientKey.asBuildConfigLiteral())
        buildConfigField("String", "TIKTOK_REDIRECT_URI", tiktokRedirectUri.asBuildConfigLiteral())
        buildConfigField("String", "GEOZEN_OAUTH_BASE_URL", geozenOauthBaseUrl.asBuildConfigLiteral())
        buildConfigField("String", "GEOZEN_LIVE_RELAY_URL", geozenLiveRelayUrl.asBuildConfigLiteral())
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    signingConfigs {
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debugConfig")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // AndroidX Media3 ExoPlayer: native music playback engine.
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-common:1.5.1")
    // CameraX engine for native camera sources and camera lifecycle integration.
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    // Media3 streaming extensions for HLS/DASH playback sources used by Songs.
    implementation("androidx.media3:media3-exoplayer-hls:1.5.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.5.1")
    // TikTokLiveJava runs in the backend JVM worker; Android only consumes relay status/events.
    // RootEncoder remains the single screen/audio encoding and RTMP transport engine.
    implementation("com.github.pedroSG94.RootEncoder:library:2.8.1")
    testImplementation("junit:junit:4.13.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
