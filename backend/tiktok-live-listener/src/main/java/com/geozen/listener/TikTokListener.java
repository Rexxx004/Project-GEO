package com.geozen.listener;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.jwdeveloper.tiktok.api.data.events.common.TikTokEvent;
import io.github.jwdeveloper.tiktok.api.live.LiveClient;
import io.github.jwdeveloper.tiktok.client.TikTokLive;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/**
 * Server-side TikTokLiveJava host listener.
 * TikTokLiveJava depends on java.net.http and Java-WebSocket, so it must run on a JVM,
 * not inside Android's runtime. This worker forwards real events to GEOZEN's relay.
 */
public final class TikTokListener {
  private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
  private static final OkHttpClient HTTP = new OkHttpClient.Builder()
      .callTimeout(8, TimeUnit.SECONDS).build();
  private static final String RELAY = env("GEOZEN_LIVE_RELAY_URL", "").replaceAll("/+$", "");
  private static final String TOKEN = env("GEOZEN_SONG_REQUEST_TOKEN", "");
  private static final String USERNAME = env("TIKTOK_USERNAME", "").replaceFirst("^@", "");
  private static final ScheduledExecutorService RETRIES = Executors.newSingleThreadScheduledExecutor(r -> {
    Thread thread = new Thread(r, "geozen-tiktok-reconnect");
    thread.setDaemon(true);
    return thread;
  });

  public static void main(String[] args) throws Exception {
    if (USERNAME.isBlank()) throw new IllegalStateException("TIKTOK_USERNAME is required");
    if (RELAY.isBlank()) throw new IllegalStateException("GEOZEN_LIVE_RELAY_URL is required");
    if (TOKEN.length() < 32) throw new IllegalStateException("GEOZEN_SONG_REQUEST_TOKEN must be at least 32 characters");
    connect();
    new CountDownLatch(1).await();
  }

  private static void connect() {
    status("connecting", "Connecting to @" + USERNAME);
    try {
      var builder = TikTokLive.newClient(USERNAME)
          .configure(settings -> {
            settings.setRetryOnConnectionFailure(true);
            settings.setRetryConnectionTimeout(Duration.ofSeconds(30));
            settings.setPrintToConsole(true);
            settings.setLogLevel(Level.WARNING);
          })
          .onEvent(TikTokEvent.class, (client, event) -> handle(event))
          .onConnected((client, event) -> status("connected", "Connected to @" + USERNAME))
          .onDisconnected((client, event) -> {
            status("reconnecting", "TikTok LIVE connection disconnected; retrying in 30 seconds");
            RETRIES.schedule(() -> client.connectAsync().exceptionally(error -> {
              status("error", error.getCause() != null ? error.getCause().toString() : error.toString());
              RETRIES.schedule(TikTokListener::connect, 30, TimeUnit.SECONDS);
              return null;
            }), 30, TimeUnit.SECONDS);
          })
          .onError((client, event) -> status("error", read(event, "getException")));
      builder.buildAndConnectAsync().whenComplete((client, error) -> {
        if (error != null) {
          status("error", error.getCause() != null ? error.getCause().toString() : error.toString());
          RETRIES.schedule(TikTokListener::connect, 30, TimeUnit.SECONDS);
        }
      });
    } catch (Throwable error) {
      status("error", error.toString());
      RETRIES.schedule(TikTokListener::connect, 30, TimeUnit.SECONDS);
    }
  }

  private static void handle(TikTokEvent event) {
    String name = event.getClass().getSimpleName();
    String type = switch (name) {
      case "TikTokCommentEvent" -> "comment";
      case "TikTokGiftEvent" -> "gift";
      case "TikTokGiftComboEvent" -> "gift_combo";
      case "TikTokFollowEvent" -> "follow";
      case "TikTokShareEvent" -> "share";
      case "TikTokJoinEvent" -> "join";
      case "TikTokLikeEvent" -> "like";
      case "TikTokQuestionEvent" -> "question";
      case "TikTokSubscribeEvent" -> "subscribe";
      case "TikTokEmoteEvent" -> "emote";
      case "TikTokRoomInfoEvent" -> "viewer";
      case "TikTokLiveEndedEvent" -> "live_ended";
      default -> null;
    };
    if (type == null) return;
    if ("live_ended".equals(type)) {
      status("stopped", "TikTok LIVE has ended");
      return;
    }
    if ("gift_combo".equals(type) && !"Finished".equals(read(event, "getComboState"))) return;

    Object user = object(event, "getUser");
    Object gift = object(event, "getGift");
    Object room = object(event, "getRoomInfo");
    JsonObject data = new JsonObject();
    data.addProperty("type", type);
    data.addProperty("hostUsername", USERNAME);
    data.addProperty("username", first(user, "getName", "getUniqueId", "getDisplayId", "getUserName", "unknown"));
    data.addProperty("nickname", first(user, "getProfileName", "getNickname", "getDisplayName", "Penonton"));
    data.addProperty("text", first(event, "getText", "getComment", ""));
    data.addProperty("giftName", first(gift, "getName", "unknown"));
    data.addProperty("giftCount", Math.max(1, number(event, "getCombo", "getRepeatCount", "getCount")));
    data.addProperty("diamondCount", number(gift, "getDiamondCost"));
    data.addProperty("likeCount", number(event, "getLikes", "getLikeCount", "getCount"));
    data.addProperty("likeTotal", number(event, "getTotalLikes"));
    data.addProperty("viewerCount", number(room, "getViewersCount"));
    data.addProperty("isFollower", bool(user, "isFollower"));
    data.addProperty("isModerator", bool(user, "isModerator"));
    data.addProperty("isAdmin", bool(user, "isAdmin"));
    data.addProperty("isLiveHost", bool(user, "isLiveHost"));
    post("/internal/native-event", data);
  }

  private static void status(String state, String message) {
    JsonObject body = new JsonObject();
    body.addProperty("state", state);
    body.addProperty("message", message == null ? "" : message);
    post("/internal/native-status", body);
  }

  private static void post(String path, JsonObject payload) {
    if (RELAY.isBlank() || TOKEN.isBlank()) return;
    Request request = new Request.Builder().url(RELAY + path)
        .header("Authorization", "Bearer " + TOKEN)
        .post(RequestBody.create(payload.toString(), JSON)).build();
    HTTP.newCall(request).enqueue(new okhttp3.Callback() {
      @Override public void onFailure(okhttp3.Call call, java.io.IOException e) {
        System.err.println("Relay request failed: " + e.getMessage());
      }
      @Override public void onResponse(okhttp3.Call call, okhttp3.Response response) {
        try (response) {
          if (!response.isSuccessful()) System.err.println("Relay rejected request: HTTP " + response.code());
        }
      }
    });
  }

  private static Object object(Object target, String method) {
    if (target == null) return null;
    try { return target.getClass().getMethod(method).invoke(target); }
    catch (Exception ignored) { return null; }
  }
  private static String read(Object target, String method) {
    Object value = object(target, method);
    return value == null ? "" : value.toString();
  }
  private static String first(Object target, String a, String b, String c, String fallback) {
    for (String method : new String[]{a,b,c}) {
      String value = read(target, method);
      if (!value.isBlank()) return value;
    }
    return fallback;
  }
  private static String first(Object target, String a, String b, String c, String d, String fallback) {
    for (String method : new String[]{a,b,c,d}) {
      String value = read(target, method);
      if (!value.isBlank()) return value;
    }
    return fallback;
  }
  private static long number(Object target, String... methods) {
    for (String method : methods) {
      String value = read(target, method);
      try { return Long.parseLong(value); } catch (Exception ignored) { }
    }
    return 0L;
  }
  private static boolean bool(Object target, String method) {
    return Boolean.parseBoolean(read(target, method));
  }
  private static String env(String key, String fallback) {
    String value = System.getenv(key);
    return value == null || value.isBlank() ? fallback : value.trim();
  }
}
