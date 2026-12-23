package com.geozen.listener;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.jwdeveloper.tiktok.api.data.events.common.TikTokEvent;
import io.github.jwdeveloper.tiktok.api.live.LiveClient;
import io.github.jwdeveloper.tiktok.client.TikTokLive;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;

import java.io.IOException;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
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
  private static final String EULER_API_KEY = env("EULER_API_KEY", "");
  // TikTokLiveJava chat publishing requires TikTok web session cookies; OAuth access tokens are not interchangeable.
  private static final String TIKTOK_SESSION_ID = env("GEOZEN_TIKTOK_SESSION_ID", "");
  private static final String TIKTOK_TARGET_IDC = env("GEOZEN_TIKTOK_TARGET_IDC", "");
  private static final int CONTROL_PORT = Integer.parseInt(env("GEOZEN_LISTENER_CONTROL_PORT", "8788"));
  private static final Object LOCK = new Object();
  private static final ConcurrentHashMap<String, ListenerSession> ACTIVE = new ConcurrentHashMap<>();
  private static final int MAX_ACTIVE_LISTENERS = maxConcurrentListeners();

  private static final class ListenerSession {
    final String openId;
    final String username;
    volatile LiveClient client;
    volatile String state = "connecting";
    volatile long lastHeartbeatAt = System.currentTimeMillis();
    final AtomicBoolean reconnectScheduled = new AtomicBoolean(false);
    volatile long lastChatSentAt = 0L;
    ListenerSession(String openId, String username) {
      this.openId = openId;
      this.username = username;
    }
  }

  private static int maxConcurrentListeners() {
    try {
      return Math.max(1, Math.min(500,
          Integer.parseInt(env("GEOZEN_EULER_MAX_CONCURRENT_LISTENERS", "1"))));
    } catch (NumberFormatException ignored) {
      return 1;
    }
  }

  private static final ScheduledExecutorService RETRIES = Executors.newSingleThreadScheduledExecutor(r -> {
    Thread thread = new Thread(r, "geozen-tiktok-reconnect");
    thread.setDaemon(true);
    return thread;
  });

  public static void main(String[] args) throws Exception {
    if (RELAY.isBlank()) throw new IllegalStateException("GEOZEN_LIVE_RELAY_URL is required");
    if (TOKEN.length() < 32) throw new IllegalStateException("GEOZEN_SONG_REQUEST_TOKEN must be at least 32 characters");
    startControlServer();
    RETRIES.scheduleAtFixedRate(TikTokListener::disconnectExpiredSessions, 30, 30, TimeUnit.SECONDS);
    new CountDownLatch(1).await();
  }

  private static void startControlServer() throws IOException {
    HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0", CONTROL_PORT), 32);
    ExecutorService executor = Executors.newCachedThreadPool();
    server.setExecutor(executor);
    server.createContext("/health", exchange -> respond(exchange, 200, json(
        "ok", true,
        "engine", "Euler Stream WebSocket",
        "configured", !EULER_API_KEY.isBlank(),
        "chatPublishingConfigured", !TIKTOK_SESSION_ID.isBlank() && !TIKTOK_TARGET_IDC.isBlank(),
        "listener", aggregateState(),
        "connections", ACTIVE.size(),
        "capacity", MAX_ACTIVE_LISTENERS)));
    server.createContext("/internal/connect", exchange -> handleControl(exchange, true));
    server.createContext("/internal/disconnect", exchange -> handleControl(exchange, false));
    server.createContext("/internal/heartbeat", TikTokListener::handleHeartbeat);
    server.createContext("/internal/send-chat", TikTokListener::handleSendChat);
    server.start();
    System.out.println("GEOZEN Euler listener control API listening on :" + CONTROL_PORT);
  }

  private static void handleControl(HttpExchange exchange, boolean connect) throws IOException {
    if (!"POST".equals(exchange.getRequestMethod())) {
      respond(exchange, 405, json("error", "method_not_allowed"));
      return;
    }
    String supplied = exchange.getRequestHeaders().getFirst("Authorization");
    if (!safeEqual("Bearer " + TOKEN, supplied == null ? "" : supplied)) {
      respond(exchange, 401, json("error", "unauthorized"));
      return;
    }
    JsonObject body;
    try {
      body = JsonParser.parseString(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
    } catch (RuntimeException error) {
      respond(exchange, 400, json("error", "invalid_body"));
      return;
    }
    String openId = body.has("openId") ? body.get("openId").getAsString() : "";
    if (!openId.matches("[A-Za-z0-9_-]{4,128}")) {
      respond(exchange, 400, json("error", "invalid_account"));
      return;
    }

    if (connect) {
      String username = body.has("username") ? body.get("username").getAsString().trim().replaceFirst("^@", "") : "";
      if (!username.matches("[A-Za-z0-9._]{2,24}")) {
        respond(exchange, 400, json("error", "invalid_username"));
        return;
      }
      if (EULER_API_KEY.isBlank()) {
        respond(exchange, 503, json("error", "euler_api_key_not_configured"));
        return;
      }
      synchronized (LOCK) {
        ListenerSession existing = ACTIVE.get(openId);
        if (existing != null && existing.username.equalsIgnoreCase(username)) {
          respond(exchange, 200, json("state", existing.state, "username", username,
              "connections", ACTIVE.size(), "capacity", MAX_ACTIVE_LISTENERS));
          return;
        }
        if (existing != null) disconnectSession(existing, "Listener target changed.");
        if (ACTIVE.size() >= MAX_ACTIVE_LISTENERS) {
          respond(exchange, 429, json("error", "listener_capacity_reached",
              "connections", ACTIVE.size(), "capacity", MAX_ACTIVE_LISTENERS));
          return;
        }
        ListenerSession session = new ListenerSession(openId, username);
        ACTIVE.put(openId, session);
        status(session, "connecting", "Menghubungkan ke LIVE @" + username + " melalui Euler Stream.");
        connect(session);
      }
      respond(exchange, 202, json("state", "connecting", "username", username,
          "connections", ACTIVE.size(), "capacity", MAX_ACTIVE_LISTENERS));
      return;
    }

    synchronized (LOCK) {
      ListenerSession session = ACTIVE.get(openId);
      if (session != null) disconnectSession(session, "Pemantauan LIVE dihentikan.");
    }
    respond(exchange, 200, json("state", "stopped", "connections", ACTIVE.size(),
        "capacity", MAX_ACTIVE_LISTENERS));
  }

  private static void handleSendChat(HttpExchange exchange) throws IOException {
    if (!"POST".equals(exchange.getRequestMethod())) {
      respond(exchange, 405, json("error", "method_not_allowed"));
      return;
    }
    String supplied = exchange.getRequestHeaders().getFirst("Authorization");
    if (!safeEqual("Bearer " + TOKEN, supplied == null ? "" : supplied)) {
      respond(exchange, 401, json("error", "unauthorized"));
      return;
    }
    JsonObject body;
    try {
      body = JsonParser.parseString(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
    } catch (RuntimeException error) {
      respond(exchange, 400, json("error", "invalid_body"));
      return;
    }
    String openId = body.has("openId") ? body.get("openId").getAsString() : "";
    String message = body.has("text") ? body.get("text").getAsString().trim() : "";
    if (!openId.matches("[A-Za-z0-9_-]{4,128}") || message.isBlank() || message.length() > 300) {
      respond(exchange, 400, json("error", "invalid_message"));
      return;
    }
    if (TIKTOK_SESSION_ID.isBlank() || TIKTOK_TARGET_IDC.isBlank()) {
      respond(exchange, 503, json("error", "chat_publishing_credentials_not_configured",
          "message", "TikTok OAuth does not provide the web session cookies required by this chat publisher."));
      return;
    }
    ListenerSession session = ACTIVE.get(openId);
    if (session == null || session.client == null || !"connected".equals(session.state)) {
      respond(exchange, 409, json("error", "listener_not_connected"));
      return;
    }
    synchronized (session) {
      long now = System.currentTimeMillis();
      if (now - session.lastChatSentAt < 1500L) {
        respond(exchange, 429, json("error", "chat_rate_limited"));
        return;
      }
      session.lastChatSentAt = now;
    }
    try {
      boolean accepted = session.client.sendChat(message);
      if (!accepted) {
        respond(exchange, 502, json("error", "tiktok_chat_send_failed", "accepted", false));
        return;
      }
      respond(exchange, 200, json("ok", true, "accepted", true,
          "message", "TikTokLiveJava menerima perintah kirim. Pastikan pesan muncul di chat LIVE."));
    } catch (Throwable error) {
      respond(exchange, 502, json("error", "tiktok_chat_send_error",
          "detail", error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage()));
    }
  }

  private static void handleHeartbeat(HttpExchange exchange) throws IOException {
    if (!"POST".equals(exchange.getRequestMethod())) {
      respond(exchange, 405, json("error", "method_not_allowed"));
      return;
    }
    String supplied = exchange.getRequestHeaders().getFirst("Authorization");
    if (!safeEqual("Bearer " + TOKEN, supplied == null ? "" : supplied)) {
      respond(exchange, 401, json("error", "unauthorized"));
      return;
    }
    JsonObject body;
    try {
      body = JsonParser.parseString(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
    } catch (RuntimeException error) {
      respond(exchange, 400, json("error", "invalid_body"));
      return;
    }
    String openId = body.has("openId") ? body.get("openId").getAsString() : "";
    ListenerSession session = ACTIVE.get(openId);
    if (session == null) {
      respond(exchange, 404, json("error", "listener_not_active"));
      return;
    }
    session.lastHeartbeatAt = System.currentTimeMillis();
    respond(exchange, 200, json("ok", true));
  }

  private static void disconnectExpiredSessions() {
    long now = System.currentTimeMillis();
    synchronized (LOCK) {
      for (ListenerSession session : ACTIVE.values()) {
        if (now - session.lastHeartbeatAt > 90_000L) {
          disconnectSession(session, "Monitor GEOZEN tidak mengirim heartbeat; listener dihentikan.");
        }
      }
    }
  }

  private static String aggregateState() {
    if (ACTIVE.isEmpty()) return "stopped";
    boolean connected = ACTIVE.values().stream().anyMatch(session -> "connected".equals(session.state));
    if (connected) return "connected";
    boolean errored = ACTIVE.values().stream().anyMatch(session -> "error".equals(session.state));
    return errored ? "error" : "connecting";
  }

  private static void connect(ListenerSession session) {
    if (ACTIVE.get(session.openId) != session) return;
    try {
      session.state = "connecting";
      var builder = TikTokLive.newClient(session.username)
          .configure(settings -> {
            settings.setRetryOnConnectionFailure(true);
            settings.setRetryConnectionTimeout(Duration.ofSeconds(30));
            settings.setPrintToConsole(true);
            settings.setLogLevel(Level.WARNING);
            settings.setUseEulerstreamWebsocket(true);
            settings.setApiKey(EULER_API_KEY);
            if (!TIKTOK_SESSION_ID.isBlank()) settings.setSessionId(TIKTOK_SESSION_ID);
            if (!TIKTOK_TARGET_IDC.isBlank()) settings.setTtTargetIdc(TIKTOK_TARGET_IDC);
          })
          .onEvent(TikTokEvent.class, (client, event) -> handle(session, event))
          .onConnected((client, event) -> {
            session.reconnectScheduled.set(false);
            statusIfActive(session, client, "connected",
                "Euler Stream terhubung ke @" + session.username);
          })
          .onDisconnected((client, event) -> {
            statusIfActive(session, client, "reconnecting",
                "Koneksi LIVE terputus; mencoba kembali dalam 30 detik.");
            scheduleReconnect(session, client);
          })
          .onError((client, event) -> statusIfActive(session, client, "error", read(event, "getException")));
      LiveClient client = builder.build();
      session.client = client;
      client.connectAsync().whenComplete((connected, error) -> {
        if (error != null && isCurrent(session, client)) {
          status(session, "error", error.getCause() != null ? error.getCause().toString() : error.toString());
          scheduleReconnect(session, client);
        }
      });
    } catch (Throwable error) {
      if (ACTIVE.get(session.openId) == session) status(session, "error", error.toString());
    }
  }

  private static boolean isCurrent(ListenerSession session, LiveClient client) {
    return ACTIVE.get(session.openId) == session && session.client == client;
  }

  private static void scheduleReconnect(ListenerSession session, LiveClient client) {
    if (!isCurrent(session, client)) return;
    if (!session.reconnectScheduled.compareAndSet(false, true)) return;
    RETRIES.schedule(() -> {
      session.reconnectScheduled.set(false);
      reconnect(session, client);
    }, 30, TimeUnit.SECONDS);
  }

  private static void reconnect(ListenerSession session, LiveClient client) {
    if (!isCurrent(session, client)) return;
    client.connectAsync().whenComplete((connected, error) -> {
      if (error != null && isCurrent(session, client)) {
        status(session, "error", error.getCause() != null ? error.getCause().toString() : error.toString());
        scheduleReconnect(session, client);
      }
    });
  }

  private static void disconnectSession(ListenerSession session, String message) {
    if (!ACTIVE.remove(session.openId, session)) return;
    session.state = "stopped";
    LiveClient client = session.client;
    session.client = null;
    if (client != null) client.disconnect();
    status(session, "stopped", message);
  }

  private static void statusIfActive(ListenerSession session, LiveClient client,
                                     String state, String message) {
    if (!isCurrent(session, client)) return;
    status(session, state, message);
  }

  private static void handle(ListenerSession session, TikTokEvent event) {
    if (ACTIVE.get(session.openId) != session) return;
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
      synchronized (LOCK) {
        disconnectSession(session, "TikTok LIVE telah berakhir.");
      }
      return;
    }
    if ("gift_combo".equals(type) && !"Finished".equals(read(event, "getComboState"))) return;

    Object user = object(event, "getUser");
    Object gift = object(event, "getGift");
    Object room = object(event, "getRoomInfo");
    JsonObject data = new JsonObject();
    data.addProperty("type", type);
    data.addProperty("openId", session.openId);
    data.addProperty("hostUsername", session.username);
    data.addProperty("username", first(user, "getName", "getUniqueId", "getDisplayId", "getUserName", "unknown"));
    data.addProperty("nickname", first(user, "getProfileName", "getNickname", "getDisplayName", "Penonton"));
    data.addProperty("text", first(event, "getText", "getComment", ""));
    data.addProperty("giftName", first(gift, "getName", "unknown"));
    data.addProperty("giftCount", Math.max(1, number(event, "getCombo", "getRepeatCount", "getCount")));
    data.addProperty("diamondCount", number(gift, "getDiamondCost"));
    data.addProperty("likeCount", number(event, "getLikes", "getLikeCount", "getCount"));
    long likeTotal = number(event, "getTotalLikes");
    if ("like".equals(type) || likeTotal > 0L) data.addProperty("likeTotal", likeTotal);
    long viewerCount = number(room, "getViewersCount");
    if ("viewer".equals(type) || viewerCount > 0L) data.addProperty("viewerCount", viewerCount);
    data.addProperty("isFollower", bool(user, "isFollower"));
    data.addProperty("isModerator", bool(user, "isModerator"));
    data.addProperty("isAdmin", bool(user, "isAdmin"));
    data.addProperty("isLiveHost", bool(user, "isLiveHost"));
    post("/internal/native-event", data);
  }

  private static void status(ListenerSession session, String state, String message) {
    session.state = state;
    JsonObject body = new JsonObject();
    body.addProperty("openId", session.openId);
    body.addProperty("state", state);
    body.addProperty("message", message == null ? "" : message);
    body.addProperty("hostUsername", session.username);
    post("/internal/native-status", body);
  }

  private static JsonObject json(Object... values) {
    JsonObject result = new JsonObject();
    for (int i = 0; i + 1 < values.length; i += 2) {
      Object value = values[i + 1];
      if (value instanceof Boolean bool) result.addProperty(String.valueOf(values[i]), bool);
      else if (value instanceof Number number) result.addProperty(String.valueOf(values[i]), number);
      else result.addProperty(String.valueOf(values[i]), String.valueOf(value));
    }
    return result;
  }

  private static void respond(HttpExchange exchange, int code, JsonObject body) throws IOException {
    byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
    exchange.getResponseHeaders().set("Cache-Control", "no-store");
    exchange.sendResponseHeaders(code, bytes.length);
    try (var output = exchange.getResponseBody()) {
      output.write(bytes);
    }
  }

  private static boolean safeEqual(String expected, String supplied) {
    return java.security.MessageDigest.isEqual(
        expected.getBytes(StandardCharsets.UTF_8),
        supplied.getBytes(StandardCharsets.UTF_8));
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
  private static String first(Object target, String... methods) {
    if (methods.length == 0) return "";
    String fallback = methods[methods.length - 1];
    for (int i = 0; i < methods.length - 1; i++) {
      String value = read(target, methods[i]);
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
