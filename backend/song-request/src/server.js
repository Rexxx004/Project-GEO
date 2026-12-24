import "dotenv/config";
import express from "express";
import http from "node:http";
import { Server } from "socket.io";
import crypto from "node:crypto";
import { RelayEventQueue } from "./relay-queue.js";

const PORT = Number(process.env.GEOZEN_NODE_PORT || process.env.ALLOCATION_PORT || process.env.PORT || process.env.SERVER_PORT || 8787);
const HOST_TOKEN = process.env.GEOZEN_SONG_REQUEST_TOKEN || "";
const CONFIGURED_TIKTOK_OPEN_ID = String(process.env.GEOZEN_TIKTOK_OPEN_ID || "");
const MAX_QUEUE = 20;
const MAX_QUERY_LENGTH = 160;
const MAX_TRACK_SECONDS = 600;
const MAX_LIVE_EVENTS = 100;
const configuredAudiusBase = String(process.env.GEOZEN_AUDIOUS_API_BASE_URL || "").trim().replace(/\/+$/, "");
function validAudiusBase(value) {
  try {
    const parsed = new URL(value);
    return parsed.protocol === "https:" ||
      (parsed.protocol === "http:" && ["127.0.0.1", "localhost"].includes(parsed.hostname));
  } catch { return false; }
}
const AUDIOUS_API_BASES = [...new Set([
  ...(configuredAudiusBase && validAudiusBase(configuredAudiusBase) ? [configuredAudiusBase] : []),
  "https://api.audius.co/v1",
  "https://discoveryprovider.audius.co/v1"
])];
if (!HOST_TOKEN || HOST_TOKEN.length < 32) throw new Error("GEOZEN_SONG_REQUEST_TOKEN must contain at least 32 characters.");

const app = express();
app.disable("x-powered-by");
app.use(express.json({ limit: "16kb" }));
const allowedOrigins = (process.env.CORS_ORIGINS || "").split(",").map(v => v.trim()).filter(Boolean);
app.use((req, res, next) => {
  const origin = req.headers.origin;
  if (origin && allowedOrigins.includes(origin)) {
    res.setHeader("Access-Control-Allow-Origin", origin);
    res.setHeader("Vary", "Origin");
  }
  res.setHeader("Access-Control-Allow-Headers", "Content-Type, Authorization");
  res.setHeader("Access-Control-Allow-Methods", "GET, POST, DELETE, OPTIONS");
  if (req.method === "OPTIONS") return res.sendStatus(204);
  next();
});
function safeEqual(a, b) {
  const left = Buffer.from(String(a));
  const right = Buffer.from(String(b));
  return left.length === right.length && crypto.timingSafeEqual(left, right);
}
function requireHost(req, res, next) {
  const supplied = (req.headers.authorization || "").replace(/^Bearer\s+/i, "");
  if (!safeEqual(supplied, HOST_TOKEN)) return res.status(401).json({ error: "unauthorized" });
  next();
}
async function resolveGeozenSession(token) {
  const oauthBase = String(process.env.GEOZEN_OAUTH_BASE_URL || "").replace(/\/+$/, "");
  if (!oauthBase || token.length < 32 || token.length > 256) return null;
  const response = await fetch(oauthBase + "/v1/tiktok/session", {
    method: "GET",
    headers: { authorization: `Bearer ${token}`, accept: "application/json" },
    signal: AbortSignal.timeout(5000)
  });
  if (!response.ok) return null;
  const session = await response.json();
  if (session?.connected !== true || !session?.profile?.openId) return null;
  return {
    openId: String(session.profile.openId),
    displayName: String(session.profile.displayName || ""),
    username: String(session.profile.username || "")
  };
}
const server = http.createServer(app);
const io = new Server(server, { cors: { origin: allowedOrigins.length ? allowedOrigins : false, methods: ["GET", "POST"] } });
// Android clients authenticate with a short-lived GEOZEN OAuth session token.
io.use(async (socket, next) => {
  const token = String(socket.handshake.auth?.token || "");
  if (safeEqual(token, HOST_TOKEN)) return next();
  try {
    const session = await resolveGeozenSession(token);
    if (!session) return next(new Error("unauthorized"));
    socket.data.geozenSession = session;
    return next();
  } catch {
    return next(new Error("session_validation_unavailable"));
  }
});

const accountStates = new Map();
const activeListeners = new Map();
function accountRoom(openId) { return "geozen-account:" + String(openId); }
function stateFor(openId) {
  const key = String(openId || "");
  if (!key) throw new Error("TikTok account ID is required.");
  let state = accountStates.get(key);
  if (!state) {
    state = { queue: [], current: null, listenerState: "stopped", lastError: "",
      liveEvents: [], viewerCount: null, likeTotal: null, likerTotals: new Map(), username: "", liveSessionStartedAt: 0,
      nativeEventIds: new Set(), nativeEventIdOrder: [],
      songSettings: { enabled: true, maxQueue: 20, cooldownSeconds: 10, rejectDuplicates: true },
      requestCooldowns: new Map() };
    accountStates.set(key, state);
  }
  return state;
}
function resetLiveSessionIfNeeded(openId, sessionStartedAt) {
  const startedAt = Number(sessionStartedAt);
  const state = stateFor(openId);
  if (!Number.isSafeInteger(startedAt) || startedAt <= 0 || state.liveSessionStartedAt === startedAt) return false;
  state.liveSessionStartedAt = startedAt;
  state.liveEvents = [];
  state.viewerCount = 0;
  state.likeTotal = 0;
  state.likerTotals.clear();
  emitAccount(openId, "live_stats", {
    viewerCount: 0, likeTotal: 0, topLikers: [], sessionReset: true,
    sessionStartedAt: startedAt,
    listener: state.listenerState, listenerUsername: state.username || null
  });
  return true;
}
function defaultAccountId() {
  if (CONFIGURED_TIKTOK_OPEN_ID) return CONFIGURED_TIKTOK_OPEN_ID;
  if (activeListeners.size === 1) return activeListeners.keys().next().value;
  return "";
}
function eventUser(data) {
  return {
    username: data?.user?.displayId || data?.user?.uniqueId || data?.username || "unknown",
    nickname: data?.user?.nickname || data?.nickname || data?.user?.displayId || "Unknown"
  };
}
function topLikers(state) {
  return [...state.likerTotals.entries()].sort((a, b) => b[1] - a[1]).slice(0, 50)
    .map(([username, likes]) => ({ username, nickname: username, likes }));
}
// Webhook targets are account-scoped. Legacy targets without openId are allowed only
// when the service is explicitly restricted to one account via GEOZEN_TIKTOK_OPEN_ID.
function loadWebhookTargets() {
  const raw = process.env.GEOZEN_WEBHOOKS_JSON || "[]";
  let parsed;
  try { parsed = JSON.parse(raw); } catch { throw new Error("GEOZEN_WEBHOOKS_JSON must be valid JSON."); }
  if (!Array.isArray(parsed)) throw new Error("GEOZEN_WEBHOOKS_JSON must be a JSON array.");
  return parsed.map((item, index) => {
    const target = new URL(String(item?.url || ""));
    if (target.protocol !== "https:" || !target.hostname || target.username || target.password) {
      throw new Error(`Webhook target ${index + 1} must be a valid HTTPS URL without embedded credentials.`);
    }
    const openId = String(item?.openId || "");
    if (openId && !/^[A-Za-z0-9_-]{4,128}$/.test(openId)) {
      throw new Error(`Webhook target ${index + 1} has an invalid openId.`);
    }
    const events = Array.isArray(item.events) ? item.events.map(String) : ["*"];
    return { openId, url: target.toString(), secret: String(item.secret || ""), events };
  });
}
const webhookTargets = loadWebhookTargets();
async function deliverWebhook(target, event) {
  const body = JSON.stringify({ source: "GEOZEN", type: event.type, event });
  const headers = { "Content-Type": "application/json", "Accept": "application/json", "User-Agent": "GEOZEN-Webhook/1.0" };
  if (target.secret) headers["X-GEOZEN-Signature"] = "sha256=" + crypto.createHmac("sha256", target.secret).update(body).digest("hex");
  for (let attempt = 0; attempt < 2; attempt++) {
    try {
      const response = await fetch(target.url, { method: "POST", headers, body, redirect: "manual", signal: AbortSignal.timeout(7000) });
      if (response.status >= 200 && response.status < 300) return;
      if (response.status >= 300 && response.status < 500) {
        process.stderr.write(`GEOZEN webhook rejected event (${response.status}) at ${new URL(target.url).host}\\n`);
        return;
      }
    } catch (error) {
      if (attempt === 1) process.stderr.write(`GEOZEN webhook delivery failed: ${error?.message || "network error"}\\n`);
    }
    if (attempt === 0) await new Promise(resolve => setTimeout(resolve, 500));
  }
}
function dispatchWebhooks(openId, event) {
  const account = String(openId || "");
  const targets = webhookTargets.filter(target => {
    const ownerMatches = target.openId ? target.openId === account : CONFIGURED_TIKTOK_OPEN_ID === account;
    return ownerMatches && (target.events.includes("*") || target.events.includes(event.type));
  });
  for (const target of targets) void deliverWebhook(target, event);
}
const CLOUDFLARE_RELAY_URL = String(process.env.GEOZEN_CLOUDFLARE_RELAY_URL || "").replace(/\/+$/, "");
const CLOUDFLARE_RELAY_SECRET = String(process.env.GEOZEN_CLOUDFLARE_RELAY_SECRET || "");
const LISTENER_CONTROL_URL = String(process.env.GEOZEN_LISTENER_CONTROL_URL || "").replace(/\/+$/, "");
async function publishCloudflareRelay(packet) {
  const response = await fetch(CLOUDFLARE_RELAY_URL + "/v1/internal/live/event", {
    method: "POST",
    headers: { "content-type": "application/json", authorization: "Bearer " + CLOUDFLARE_RELAY_SECRET },
    body: JSON.stringify(packet),
    signal: AbortSignal.timeout(5000)
  });
  if (!response.ok) throw new Error("Cloudflare relay returned HTTP " + response.status);
}
const cloudflareRelayQueue = new RelayEventQueue({
  maxPending: 1024,
  attempts: 3,
  retryDelayMs: 350,
  deliver: publishCloudflareRelay,
  onFailure: error => process.stderr.write("Cloudflare relay bridge failed after retries: " + (error?.message || "network error") + "\\n")
});
function emitAccount(openId, event, data) {
  io.to(accountRoom(openId)).emit(event, data);
  if (["live_event", "live_stats", "queue_update", "song_request_accepted", "song_request_rejected", "song_command_result", "song_control", "song_settings"].includes(event) &&
      CLOUDFLARE_RELAY_URL && CLOUDFLARE_RELAY_SECRET.length >= 32 && openId) {
    if (!cloudflareRelayQueue.enqueue({ openId, event, data, relayId: crypto.randomUUID() })) {
      process.stderr.write("Cloudflare relay queue full; packet rejected for account " + openId + "\\n");
    }
  }
}
function publishLiveEvent(openId, type, data = {}) {
  const state = stateFor(openId);
  const event = { id: crypto.randomUUID(), type, timestamp: Date.now(),
    username: data.username || "unknown", nickname: data.nickname || data.username || "Unknown",
    text: data.text || "", giftName: data.giftName || "",
    giftCount: Number(data.giftCount || 0), diamondCount: Number(data.diamondCount || 0),
    likeCount: Number(data.likeCount || 0), viewerCount: data.viewerCount ?? null, likeTotal: data.likeTotal ?? null };
  state.liveEvents.unshift(event);
  if (state.liveEvents.length > MAX_LIVE_EVENTS) state.liveEvents.length = MAX_LIVE_EVENTS;
  dispatchWebhooks(openId, event);
  emitAccount(openId, "live_event", event);
  emitAccount(openId, "live_history", state.liveEvents.slice(0, 20));
  if (type === "viewer" && event.viewerCount !== null) state.viewerCount = event.viewerCount;
  if (event.likeTotal !== null && (type === "like" || event.likeTotal > 0)) state.likeTotal = event.likeTotal;
  if (type === "like") {
    const key = String(event.nickname || event.username || "unknown");
    if (key !== "unknown" && event.likeCount > 0) state.likerTotals.set(key, (state.likerTotals.get(key) || 0) + event.likeCount);
  }
  emitAccount(openId, "live_stats", { viewerCount: state.viewerCount, likeTotal: state.likeTotal,
    topLikers: topLikers(state), listener: state.listenerState, listenerUsername: state.username || null });
}
function snapshot(openId) {
  const state = stateFor(openId);
  return { current: state.current, queue: state.queue, events: state.liveEvents,
    stats: { viewerCount: state.viewerCount, likeTotal: state.likeTotal, topLikers: topLikers(state) },
    listener: { state: state.listenerState, engine: "ttl-live self-hosted signer", username: state.username || null, error: state.lastError || null } };
}
function broadcast(openId) { emitAccount(openId, "queue_update", snapshot(openId)); }
function normalizeTrack(track, requester, query, apiBase) {
  const trackId = String(track.id || "");
  const streamBase = String(apiBase || "https://api.audius.co/v1").replace(/\/+$/, "");
  return { id: crypto.randomUUID(), trackId, title: track.title || query,
    artist: track.user?.name || track.artist_name || "Audius artist",
    requester: requester || "GEOZEN", source: "audius",
    url: track.permalink || (trackId ? "https://audius.co/track/" + trackId : ""),
    streamUrl: trackId ? streamBase + "/tracks/" + encodeURIComponent(trackId) + "/stream?app_name=GEOZEN" : "",
    thumbnail: track.artwork?.["480x480"] || track.artwork?.["150x150"] || null,
    durationSeconds: Number(track.duration || 0) };
}
function addTrack(openId, track) {
  const state = stateFor(openId);
  const maxQueue = Math.max(1, Math.min(MAX_QUEUE, Number(state.songSettings.maxQueue) || MAX_QUEUE));
  if (state.queue.length + (state.current ? 1 : 0) >= maxQueue) return { ok: false, reason: "Antrean sudah mencapai batas." };
  const duplicate = [state.current, ...state.queue].filter(Boolean).some(item =>
    (item.trackId && track.trackId && String(item.trackId) === String(track.trackId)) ||
    (item.title && track.title && String(item.title).trim().toLowerCase() === String(track.title).trim().toLowerCase() &&
      String(item.artist || "").trim().toLowerCase() === String(track.artist || "").trim().toLowerCase()));
  if (state.songSettings.rejectDuplicates && duplicate) return { ok: false, reason: "Lagu tersebut sudah ada di antrean." };
  if (!state.current) state.current = track; else state.queue.push(track);
  broadcast(openId);
  return { ok: true, state: snapshot(openId) };
}
async function searchTrack(query, requester) {
  const clean = String(query || "").trim().slice(0, MAX_QUERY_LENGTH);
  if (!clean) throw new Error("Judul lagu belum diisi.");
  let lastError = null;
  for (const apiBase of AUDIOUS_API_BASES) {
    try {
      const endpoint = new URL(apiBase + "/tracks/search");
      endpoint.searchParams.set("query", clean);
      endpoint.searchParams.set("limit", "12");
      endpoint.searchParams.set("sort_method", "relevant");
      endpoint.searchParams.set("app_name", "GEOZEN");
      const headers = { accept: "application/json" };
      if (process.env.AUDIOUS_API_KEY) headers["x-api-key"] = process.env.AUDIOUS_API_KEY;
      const response = await fetch(endpoint, { headers, signal: AbortSignal.timeout(10000) });
      if (!response.ok) throw new Error(`Audius search failed (${response.status}).`);
      const result = await response.json();
      const tracks = (Array.isArray(result.data) ? result.data : [])
        .filter(track => track.id && track.is_streamable !== false &&
          Number(track.duration || 0) > 0 && Number(track.duration || 0) <= MAX_TRACK_SECONDS)
        .map(track => normalizeTrack(track, requester, clean, apiBase))
        .filter(track => track.streamUrl);
      if (tracks.length) return tracks;
    } catch (error) {
      lastError = error;
      process.stderr.write("GEOZEN Audius provider failed: " + (error?.message || "network error") + "\n");
    }
  }
  if (lastError) throw lastError;
  return [];
}

app.get("/health", (_req, res) => res.json({
  ok: true, listenerEngine: "ttl-live self-hosted signer", activeListeners: activeListeners.size,
  listenerCapacity: Number(process.env.GEOZEN_LISTENER_MAX_CONCURRENT_LISTENERS || 1),
  relayConfigured: Boolean(CLOUDFLARE_RELAY_URL && CLOUDFLARE_RELAY_SECRET.length >= 32),
  cloudflareRelayQueue: cloudflareRelayQueue.metrics()
}));
app.post("/api/session/attach", async (req, res) => {
  let session;
  try { session = await resolveGeozenSession(String(req.headers.authorization || "").replace(/^Bearer\s+/i, "")); }
  catch { return res.status(503).json({ error: "session_validation_unavailable" }); }
  if (!session) return res.status(401).json({ error: "unauthorized" });
  if (CONFIGURED_TIKTOK_OPEN_ID && CONFIGURED_TIKTOK_OPEN_ID !== session.openId) return res.status(403).json({ error: "account_mismatch" });
  return res.json({ ok: true, openId: session.openId });
});
app.get("/api/live/diagnostics", async (req, res) => {
  let session;
  try { session = await resolveGeozenSession(String(req.headers.authorization || "").replace(/^Bearer\\s+/i, "")); }
  catch { return res.status(503).json({ error: "session_validation_unavailable" }); }
  if (!session) return res.status(401).json({ error: "unauthorized" });
  if (!LISTENER_CONTROL_URL) return res.status(503).json({ error: "listener_control_not_configured" });
  try {
    const response = await fetch(LISTENER_CONTROL_URL + "/health", { signal: AbortSignal.timeout(5000) });
    const health = await response.json().catch(() => ({}));
    if (!response.ok || health?.ok !== true) return res.status(502).json({ error: "listener_health_unavailable" });
    const liveSession = (Array.isArray(health.sessions) ? health.sessions : [])
      .find(item => String(item.username || "").toLowerCase() === session.username.toLowerCase()) || null;
    const state = stateFor(session.openId);
    return res.json({
      ok: true,
      active: activeListeners.has(session.openId),
      listenerState: state.listenerState,
      engine: health.engine || "ttl-live",
      session: liveSession
    });
  } catch (error) {
    return res.status(503).json({ error: "listener_health_unreachable", detail: String(error?.message || error).slice(0, 240) });
  }
});
app.post("/api/live/connect", async (req, res) => {
  let session;
  try { session = await resolveGeozenSession(String(req.headers.authorization || "").replace(/^Bearer\s+/i, "")); }
  catch { return res.status(503).json({ error: "session_validation_unavailable" }); }
  if (!session) return res.status(401).json({ error: "unauthorized" });
  if (!LISTENER_CONTROL_URL) return res.status(503).json({ error: "listener_control_not_configured" });
  if (CONFIGURED_TIKTOK_OPEN_ID && CONFIGURED_TIKTOK_OPEN_ID !== session.openId) return res.status(403).json({ error: "account_mismatch" });
  const username = session.username.trim().replace(/^@/, "");
  if (!/^[A-Za-z0-9._]{2,24}$/.test(username)) return res.status(409).json({ error: "tiktok_username_unavailable" });
  const state = stateFor(session.openId);
  const sessionStartedAt = Number(req.body?.sessionStartedAt || 0);
  resetLiveSessionIfNeeded(session.openId, sessionStartedAt);
  const existing = activeListeners.get(session.openId);
  if (existing) {
    if (existing.username.toLowerCase() !== username.toLowerCase()) return res.status(409).json({ error: "listener_account_conflict" });
    return res.status(200).json({ state: state.listenerState, username, alreadyConnected: true });
  }
  activeListeners.set(session.openId, { username });
  state.username = username; state.listenerState = "connecting"; state.lastError = "";
  try {
    const response = await fetch(LISTENER_CONTROL_URL + "/internal/connect", {
      method: "POST",
      headers: { authorization: "Bearer " + HOST_TOKEN, "content-type": "application/json", accept: "application/json" },
      body: JSON.stringify({ openId: session.openId, username }), signal: AbortSignal.timeout(8000)
    });
    const result = await response.json().catch(() => ({}));
    if (!response.ok) {
      activeListeners.delete(session.openId);
      state.listenerState = "error"; state.lastError = String(result.error || "listener_connect_failed");
      broadcast(session.openId);
      return res.status(response.status).json(result);
    }
    state.listenerState = String(result.state || "connecting");
    broadcast(session.openId);
    return res.status(response.status).json({ ...result, listener: state.listenerState });
  } catch {
    activeListeners.delete(session.openId);
    state.listenerState = "error"; state.lastError = "listener_backend_unreachable";
    broadcast(session.openId);
    return res.status(503).json({ error: "listener_backend_unreachable" });
  }
});
app.post("/api/live/disconnect", async (req, res) => {
  let session;
  try { session = await resolveGeozenSession(String(req.headers.authorization || "").replace(/^Bearer\s+/i, "")); }
  catch { return res.status(503).json({ error: "session_validation_unavailable" }); }
  if (!session) return res.status(401).json({ error: "unauthorized" });
  if (!LISTENER_CONTROL_URL) return res.status(503).json({ error: "listener_control_not_configured" });
  if (CONFIGURED_TIKTOK_OPEN_ID && CONFIGURED_TIKTOK_OPEN_ID !== session.openId) return res.status(403).json({ error: "account_mismatch" });
  try {
    const response = await fetch(LISTENER_CONTROL_URL + "/internal/disconnect", {
      method: "POST",
      headers: { authorization: "Bearer " + HOST_TOKEN, "content-type": "application/json", accept: "application/json" },
      body: JSON.stringify({ openId: session.openId }), signal: AbortSignal.timeout(8000)
    });
    const result = await response.json().catch(() => ({}));
    if (!response.ok) return res.status(response.status).json(result);
    activeListeners.delete(session.openId);
    const state = stateFor(session.openId); state.listenerState = "stopped"; state.lastError = "";
    broadcast(session.openId);
    return res.json(result);
  } catch { return res.status(503).json({ error: "listener_backend_unreachable" }); }
});
app.post("/api/live/send-chat", async (req, res) => {
  let session;
  try { session = await resolveGeozenSession(String(req.headers.authorization || "").replace(/^Bearer\s+/i, "")); }
  catch { return res.status(503).json({ error: "session_validation_unavailable" }); }
  if (!session) return res.status(401).json({ error: "unauthorized" });
  if (!LISTENER_CONTROL_URL) return res.status(503).json({ error: "listener_control_not_configured" });
  const message = String(req.body?.text || "").trim();
  if (!message || message.length > 300) return res.status(400).json({ error: "invalid_message" });
  if (!activeListeners.has(session.openId)) return res.status(409).json({ error: "listener_not_active" });
  try {
    const response = await fetch(LISTENER_CONTROL_URL + "/internal/send-chat", {
      method: "POST",
      headers: { authorization: "Bearer " + HOST_TOKEN, "content-type": "application/json", accept: "application/json" },
      body: JSON.stringify({ openId: session.openId, text: message }), signal: AbortSignal.timeout(8000)
    });
    const result = await response.json().catch(() => ({}));
    return res.status(response.status).json(result);
  } catch { return res.status(503).json({ error: "listener_backend_unreachable" }); }
});
app.post("/api/live/heartbeat", async (req, res) => {
  let session;
  try { session = await resolveGeozenSession(String(req.headers.authorization || "").replace(/^Bearer\s+/i, "")); }
  catch { return res.status(503).json({ error: "session_validation_unavailable" }); }
  if (!session) return res.status(401).json({ error: "unauthorized" });
  if (!LISTENER_CONTROL_URL) return res.status(503).json({ error: "listener_control_not_configured" });
  if (!activeListeners.has(session.openId)) return res.status(409).json({ error: "listener_not_active" });
  try {
    const response = await fetch(LISTENER_CONTROL_URL + "/internal/heartbeat", {
      method: "POST",
      headers: { authorization: "Bearer " + HOST_TOKEN, "content-type": "application/json" },
      body: JSON.stringify({ openId: session.openId }),
      signal: AbortSignal.timeout(5000)
    });
    if (!response.ok) {
      activeListeners.delete(session.openId);
      const state = stateFor(session.openId);
      state.listenerState = "stopped";
      state.lastError = "listener_lease_expired";
      broadcast(session.openId);
      return res.status(409).json({ error: "listener_not_active" });
    }
    return res.json({ ok: true });
  } catch { return res.status(503).json({ error: "listener_backend_unreachable" }); }
});

app.get("/api/song-settings", async (req, res) => {
  let session;
  try { session = await resolveGeozenSession(String(req.headers.authorization || "").replace(/^Bearer\s+/i, "")); }
  catch { return res.status(503).json({ error: "session_validation_unavailable" }); }
  if (!session) return res.status(401).json({ error: "unauthorized" });
  if (CONFIGURED_TIKTOK_OPEN_ID && CONFIGURED_TIKTOK_OPEN_ID !== session.openId) return res.status(403).json({ error: "account_mismatch" });
  return res.json({ openId: session.openId, settings: stateFor(session.openId).songSettings });
});
app.put("/api/song-settings", async (req, res) => {
  let session;
  try { session = await resolveGeozenSession(String(req.headers.authorization || "").replace(/^Bearer\s+/i, "")); }
  catch { return res.status(503).json({ error: "session_validation_unavailable" }); }
  if (!session) return res.status(401).json({ error: "unauthorized" });
  if (CONFIGURED_TIKTOK_OPEN_ID && CONFIGURED_TIKTOK_OPEN_ID !== session.openId) return res.status(403).json({ error: "account_mismatch" });
  const body = req.body || {};
  const state = stateFor(session.openId);
  state.songSettings = {
    enabled: body.enabled !== false,
    maxQueue: Math.max(1, Math.min(MAX_QUEUE, Number.isFinite(Number(body.maxQueue)) ? Math.trunc(Number(body.maxQueue)) : 20)),
    cooldownSeconds: Math.max(0, Math.min(120, Number.isFinite(Number(body.cooldownSeconds)) ? Math.trunc(Number(body.cooldownSeconds)) : 10)),
    rejectDuplicates: body.rejectDuplicates !== false
  };
  emitAccount(session.openId, "song_settings", state.songSettings);
  return res.json({ ok: true, openId: session.openId, settings: state.songSettings });
});
app.get("/api/state", requireHost, (req, res) => {
  const openId = String(req.query.openId || defaultAccountId());
  if (!openId || (CONFIGURED_TIKTOK_OPEN_ID && openId !== CONFIGURED_TIKTOK_OPEN_ID)) return res.status(409).json({ error: "account_context_required" });
  return res.json(snapshot(openId));
});
app.get("/api/events", requireHost, (req, res) => {
  const openId = String(req.query.openId || defaultAccountId());
  if (!openId || (CONFIGURED_TIKTOK_OPEN_ID && openId !== CONFIGURED_TIKTOK_OPEN_ID)) return res.status(409).json({ error: "account_context_required" });
  const state = stateFor(openId); const limit = Math.max(1, Math.min(100, Number(req.query.limit) || 50));
  return res.json({ events: state.liveEvents.slice(0, limit), stats: { viewerCount: state.viewerCount, likeTotal: state.likeTotal }, listener: state.listenerState });
});
app.get("/api/search", requireHost, async (req, res) => {
  const query = String(req.query.q || "").trim();
  if (!query) return res.status(400).json({ error: "missing_query" });
  try {
    const tracks = await searchTrack(query, "host");
    return res.json({ tracks });
  } catch (error) {
    return res.status(502).json({ error: error.message || "search_failed" });
  }
});
app.post("/api/request", requireHost, async (req, res) => {
  const openId = String(req.body?.openId || defaultAccountId());
  if (!openId || (CONFIGURED_TIKTOK_OPEN_ID && openId !== CONFIGURED_TIKTOK_OPEN_ID)) return res.status(409).json({ error: "account_context_required" });
  try {
    const tracks = await searchTrack(req.body?.query, req.body?.requester || "host");
    if (!tracks.length) return res.status(404).json({ error: "no_search_results" });
    const result = addTrack(openId, tracks[0]);
    return res.status(result.ok ? 201 : 409).json(result.ok ? result : { error: result.reason });
  } catch (error) { return res.status(400).json({ error: error.message || "request_failed" }); }
});
app.post("/api/skip", requireHost, (req, res) => {
  const openId = String(req.body?.openId || defaultAccountId());
  if (!openId || (CONFIGURED_TIKTOK_OPEN_ID && openId !== CONFIGURED_TIKTOK_OPEN_ID)) return res.status(409).json({ error: "account_context_required" });
  const state = stateFor(openId); state.current = state.queue.shift() || null; broadcast(openId); return res.json(snapshot(openId));
});
app.delete("/api/queue/:id", requireHost, (req, res) => {
  const openId = String(req.query.openId || defaultAccountId());
  if (!openId || (CONFIGURED_TIKTOK_OPEN_ID && openId !== CONFIGURED_TIKTOK_OPEN_ID)) return res.status(409).json({ error: "account_context_required" });
  const state = stateFor(openId); state.queue = state.queue.filter(item => item.id !== req.params.id); broadcast(openId); return res.json(snapshot(openId));
});
app.delete("/api/queue", requireHost, (req, res) => {
  const openId = String(req.query.openId || defaultAccountId());
  if (!openId || (CONFIGURED_TIKTOK_OPEN_ID && openId !== CONFIGURED_TIKTOK_OPEN_ID)) return res.status(409).json({ error: "account_context_required" });
  const state = stateFor(openId); state.current = null; state.queue = []; broadcast(openId); return res.json(snapshot(openId));
});

app.post("/internal/relay/command", (req, res) => {
  const supplied = String(req.headers.authorization || "").replace(/^Bearer\s+/, "");
  if (!safeEqual(supplied, CLOUDFLARE_RELAY_SECRET)) return res.status(401).json({ error: "unauthorized" });
  const openId = String(req.body?.openId || "");
  if (!/^[A-Za-z0-9_-]{4,128}$/.test(openId)) return res.status(400).json({ error: "invalid_open_id" });
  if (CONFIGURED_TIKTOK_OPEN_ID && openId !== CONFIGURED_TIKTOK_OPEN_ID) return res.status(403).json({ error: "account_mismatch" });
  const state = stateFor(openId); const event = String(req.body?.event || "");
  if (event === "host_skip") state.current = state.queue.shift() || null;
  else if (event === "host_clear") { state.current = null; state.queue = []; }
  else if (event === "host_delete") state.queue = state.queue.filter(item => String(item.id) !== String(req.body?.data?.id ?? req.body?.data));
  else return res.status(400).json({ error: "unsupported_command" });
  broadcast(openId); return res.json({ ok: true, snapshot: snapshot(openId) });
});
io.on("connection", socket => {
  const openId = socket.data.geozenSession?.openId || CONFIGURED_TIKTOK_OPEN_ID;
  if (!openId) return;
  socket.join(accountRoom(openId));
  const state = stateFor(openId);
  socket.emit("queue_update", snapshot(openId));
  socket.emit("live_history", state.liveEvents.slice(0, 20));
  socket.emit("live_stats", { viewerCount: state.viewerCount, likeTotal: state.likeTotal, topLikers: topLikers(state), listener: state.listenerState });
  socket.on("host_skip", () => { state.current = state.queue.shift() || null; broadcast(openId); });
  socket.on("host_delete", id => { state.queue = state.queue.filter(item => item.id !== String(id)); broadcast(openId); });
  socket.on("host_clear", () => { state.current = null; state.queue = []; broadcast(openId); });
});
async function processNativeComment(openId, data) {
  const state = stateFor(openId); const user = eventUser(data); const message = String(data.text || "").trim();
  if (!message) return;
  const requester = user.nickname || user.username || "viewer";
  const username = String(user.username || "").replace(/^@/, "").toLowerCase();
  const hostName = String(data.hostUsername || "").replace(/^@/, "").toLowerCase();
  const moderators = (process.env.GEOZEN_COMMAND_MODERATORS || "").split(",").map(value => value.trim().replace(/^@/, "").toLowerCase()).filter(Boolean);
  // Following the host does not grant moderation privileges. Only the host, an
  // explicitly flagged moderator/admin, or a configured moderator may control playback.
  const privileged = Boolean(data.user?.isLiveHost === true || data.user?.isModerator === true ||
    data.user?.isAdmin === true || (username && (username === hostName || moderators.includes(username))));
  const command = message.match(/^!(play|req|request|lagu|song|sr|skip|next|pause|resume|queue|np|nowplaying|clear|vol|volume|help)(?:\s+(.+))?$/i);
  if (!command) return;
  const action = command[1].toLowerCase(); const argument = String(command[2] || "").trim();
  const emit = (event, payload) => emitAccount(openId, event, payload);
  if (["play", "req", "request", "lagu", "song", "sr"].includes(action)) {
    const settings = state.songSettings;
    if (!settings.enabled) { emit("song_request_rejected", { requester, query: argument, reason: "Song Request sedang nonaktif." }); return; }
    if (!argument) { emit("song_request_rejected", { requester, query: "", reason: "Tulis judul lagu setelah command." }); return; }
    const requestKey = username || requester.toLowerCase();
    const previousRequestAt = state.requestCooldowns.get(requestKey) || 0;
    const remainingMs = settings.cooldownSeconds * 1000 - (Date.now() - previousRequestAt);
    if (settings.cooldownSeconds > 0 && previousRequestAt > 0 && remainingMs > 0) {
      emit("song_request_rejected", { requester, query: argument, reason: "Cooldown aktif. Coba lagi dalam " + Math.ceil(remainingMs / 1000) + " detik." });
      return;
    }
    const query = argument.slice(0, MAX_QUERY_LENGTH);
    try {
      const results = await searchTrack(query, requester);
      if (!results.length) { emit("song_request_rejected", { requester, query, reason: "Lagu tidak ditemukan, tidak streamable, atau durasinya tidak didukung." }); return; }
      const result = addTrack(openId, results[0]);
      if (!result.ok) emit("song_request_rejected", { requester, query, reason: result.reason });
      else {
        if (requestKey !== "unknown") state.requestCooldowns.set(requestKey, Date.now());
        emit("song_request_accepted", { requester, track: results[0] });
      }
    } catch (error) {
      state.lastError = error.message || "search_failed";
      emit("song_request_rejected", { requester, query, reason: "Pencarian lagu gagal." });
    }
    return;
  }
  if (action === "queue") { emit("song_command_result", { requester, command: action, message: "Antrean berisi " + (state.queue.length + (state.current ? 1 : 0)) + " lagu.", state: snapshot(openId) }); return; }
  if (["np", "nowplaying"].includes(action)) { emit("song_command_result", { requester, command: action, message: state.current?.title || "Belum ada lagu yang dipilih.", state: snapshot(openId) }); return; }
  if (action === "help") { emit("song_command_result", { requester, command: action, message: "!play judul • !queue • !np • !skip • !pause • !resume • !vol 0-100 • !clear", state: snapshot(openId) }); return; }
  if (!privileged) { emit("song_request_rejected", { requester, query: message, reason: "Command kontrol hanya untuk host atau moderator yang terdaftar." }); return; }
  if (["skip", "next"].includes(action)) {
    // queue_update is authoritative for remote playback; do not also send a
    // local skip command or Android can advance twice from the same request.
    state.current = state.queue.shift() || null; broadcast(openId); return;
  }
  if (action === "clear") {
    // The empty queue_update stops remote playback on Android.
    state.current = null; state.queue = []; broadcast(openId); return;
  }
  if (action === "pause" || action === "resume") { emit("song_control", { action, requester }); return; }
  if (["vol", "volume"].includes(action)) {
    const percent = Number(argument);
    if (!argument || !Number.isInteger(percent) || percent < 0 || percent > 100) {
      emit("song_request_rejected", { requester, query: message, reason: "Gunakan !vol 0 sampai 100." }); return;
    }
    emit("song_control", { action: "volume", value: percent / 100, percent, requester });
  }
}

// Private server-to-server ingress for the JVM TikTokLiveJava worker.
app.post("/internal/native-status", (req, res) => {
  const supplied = String(req.headers.authorization || "").replace(/^Bearer\s+/i, "");
  if (!safeEqual(supplied, HOST_TOKEN)) return res.status(401).json({ error: "unauthorized" });
  const openId = String(req.body?.openId || "");
  const hostUsername = String(req.body?.hostUsername || "").replace(/^@/, "").slice(0, 80);
  const stateName = String(req.body?.state || "");
  const allowed = new Set(["connecting", "connected", "reconnecting", "stopped", "error"]);
  if (!allowed.has(stateName)) return res.status(400).json({ error: "unsupported_listener_state" });
  const active = activeListeners.get(openId);
  const state = stateFor(openId);
  const expectedUsername = active?.username || state.username;
  if (!expectedUsername || expectedUsername.toLowerCase() !== hostUsername.toLowerCase()) {
    return res.status(403).json({ error: "account_mismatch" });
  }
  if (stateName !== "stopped" && !active) {
    return res.status(409).json({ error: "listener_not_active" });
  }
  state.listenerState = stateName; state.username = hostUsername;
  state.lastError = stateName === "error" ? String(req.body?.message || "TikTok listener error").slice(0, 500) : "";
  if (stateName === "stopped") activeListeners.delete(openId);
  emitAccount(openId, "live_stats", { viewerCount: state.viewerCount, likeTotal: state.likeTotal,
    topLikers: topLikers(state), listener: state.listenerState, listenerUsername: state.username || null });
  return res.json({ ok: true, listener: state.listenerState });
});
app.post("/internal/native-event", async (req, res) => {
  const supplied = String(req.headers.authorization || "").replace(/^Bearer\s+/i, "");
  if (!safeEqual(supplied, HOST_TOKEN)) return res.status(401).json({ error: "unauthorized" });
  const body = req.body || {}; const openId = String(body.openId || "");
  const hostUsername = String(body.hostUsername || "").replace(/^@/, "").slice(0, 80);
  const active = activeListeners.get(openId);
  if (!active || active.username.toLowerCase() !== hostUsername.toLowerCase()) return res.status(403).json({ error: "account_mismatch" });
  const type = String(body.type || "");
  const allowed = new Set(["comment", "gift", "gift_combo", "follow", "share", "join", "like", "viewer", "question", "subscribe", "emote"]);
  if (!allowed.has(type)) return res.status(400).json({ error: "unsupported_event" });
  const eventId = String(body.eventId || "");
  if (eventId && !/^[A-Za-z0-9_-]{8,128}$/.test(eventId)) return res.status(400).json({ error: "invalid_event_id" });
  const accountState = stateFor(openId);
  if (eventId && accountState.nativeEventIds.has(eventId)) return res.json({ ok: true, duplicate: true });
  const data = {
    username: String(body.username || "unknown").slice(0, 80),
    nickname: String(body.nickname || body.username || "Penonton").slice(0, 120),
    text: String(body.text || "").slice(0, 2000), giftName: String(body.giftName || "").slice(0, 120),
    giftCount: Math.max(0, Math.min(100000, Number(body.giftCount || 0))),
    diamondCount: Math.max(0, Math.min(10000000, Number(body.diamondCount || 0))),
    likeCount: Math.max(0, Math.min(10000000, Number(body.likeCount || 0))),
    likeTotal: (body.likeTotal !== undefined && body.likeTotal !== null && Number.isFinite(Number(body.likeTotal)) && (type === "like" || Number(body.likeTotal) > 0))
      ? Math.max(0, Math.min(100000000000, Number(body.likeTotal))) : null,
    viewerCount: (body.viewerCount !== undefined && body.viewerCount !== null && Number.isFinite(Number(body.viewerCount)) && (type === "viewer" || Number(body.viewerCount) > 0))
      ? Math.max(0, Math.min(100000000, Number(body.viewerCount))) : null,
    hostUsername
  };
  if (eventId) {
    accountState.nativeEventIds.add(eventId);
    accountState.nativeEventIdOrder.push(eventId);
    if (accountState.nativeEventIdOrder.length > 2048) {
      const expiredId = accountState.nativeEventIdOrder.shift();
      accountState.nativeEventIds.delete(expiredId);
    }
  }
  accountState.listenerState = "connected";
  accountState.lastError = "";
  publishLiveEvent(openId, type, data);
  if (type === "comment") await processNativeComment(openId, { ...data, user: {
    displayId: data.username, uniqueId: data.username, nickname: data.nickname,
    isFollower: body.isFollower === true, isModerator: body.isModerator === true,
    isAdmin: body.isAdmin === true, isLiveHost: body.isLiveHost === true
  }});
  return res.json({ ok: true });
});

app.post("/api/native-event", async (req, res) => {
  const token = String(req.headers.authorization || "").replace(/^Bearer\s+/i, "");
  let session;
  try { session = await resolveGeozenSession(token); }
  catch { return res.status(503).json({ error: "session_validation_unavailable" }); }
  if (!session) return res.status(401).json({ error: "unauthorized" });
  if (!activeListeners.has(session.openId)) return res.status(409).json({ error: "listener_not_active" });
  const body = req.body || {}; const type = String(body.type || "");
  const allowed = new Set(["comment", "gift", "gift_combo", "follow", "share", "join", "like", "viewer", "question", "subscribe", "emote", "social"]);
  if (!allowed.has(type)) return res.status(400).json({ error: "unsupported_event" });
  const username = String(body.username || "unknown").slice(0, 80);
  const data = {
    username, nickname: String(body.nickname || username).slice(0, 120),
    text: String(body.text || "").slice(0, 2000), giftName: String(body.giftName || "").slice(0, 120),
    giftCount: Math.max(0, Math.min(100000, Number(body.giftCount || 0))),
    diamondCount: Math.max(0, Math.min(10000000, Number(body.diamondCount || 0))),
    likeCount: Math.max(0, Math.min(10000000, Number(body.likeCount || 0))),
    likeTotal: (body.likeTotal !== undefined && body.likeTotal !== null && Number.isFinite(Number(body.likeTotal)) && (type === "like" || Number(body.likeTotal) > 0))
      ? Math.max(0, Math.min(100000000000, Number(body.likeTotal))) : null,
    viewerCount: (body.viewerCount !== undefined && body.viewerCount !== null && Number.isFinite(Number(body.viewerCount)) && (type === "viewer" || Number(body.viewerCount) > 0))
      ? Math.max(0, Math.min(100000000, Number(body.viewerCount))) : null,
    hostUsername: session.username
  };
  publishLiveEvent(session.openId, type, data);
  if (type === "comment") await processNativeComment(session.openId, { ...data, user: {
    displayId: username, uniqueId: username, nickname: data.nickname,
    isFollower: body.isFollower === true, isModerator: body.isModerator === true,
    isAdmin: body.isAdmin === true, isLiveHost: body.isLiveHost === true
  }});
  return res.json({ ok: true });
});

server.listen(PORT, "0.0.0.0", () => {
  const address = server.address();
  const listeningPort = address && typeof address === "object" ? address.port : PORT;
  process.stdout.write("GEOZEN Song Request service listening on :" + listeningPort + " " + JSON.stringify({
    oauthConfigured: Boolean(String(process.env.GEOZEN_OAUTH_BASE_URL || "").trim()),
    cloudflareRelayConfigured: Boolean(CLOUDFLARE_RELAY_URL && CLOUDFLARE_RELAY_SECRET.length >= 32),
    listenerControlConfigured: Boolean(LISTENER_CONTROL_URL),
    listenerCapacity: Number(process.env.GEOZEN_LISTENER_MAX_CONCURRENT_LISTENERS || 1)
  }) + "\n");
});
async function shutdown() {
  const pending = [];
  if (LISTENER_CONTROL_URL) {
    for (const openId of activeListeners.keys()) {
      pending.push(fetch(LISTENER_CONTROL_URL + "/internal/disconnect", {
        method: "POST",
        headers: { authorization: "Bearer " + HOST_TOKEN, "content-type": "application/json" },
        body: JSON.stringify({ openId }),
        signal: AbortSignal.timeout(3000)
      }).catch(() => null));
    }
  }
  await Promise.allSettled(pending);
  activeListeners.clear();
  server.close(() => process.exit(0));
}
process.on("SIGINT", shutdown);
process.on("SIGTERM", shutdown);
