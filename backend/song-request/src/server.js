import "dotenv/config";
import express from "express";
import http from "node:http";
import { Server } from "socket.io";
import crypto from "node:crypto";

const PORT = Number(process.env.PORT || 8787);
const HOST_TOKEN = process.env.GEOZEN_SONG_REQUEST_TOKEN || "";
const MAX_QUEUE = 20;
const MAX_QUERY_LENGTH = 160;
const MAX_TRACK_SECONDS = 600;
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
    displayName: String(session.profile.displayName || "")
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
    if (activeTikTokOpenId && activeTikTokOpenId !== session.openId) return next(new Error("account_mismatch"));
    socket.data.geozenSession = session;
    return next();
  } catch {
    return next(new Error("session_validation_unavailable"));
  }
});

let queue = [];
let current = null;
let listenerState = "waiting_for_native";
let lastError = "";
const liveEvents = [];
let viewerCount = null;
let likeTotal = null;
const likerTotals = new Map();
const MAX_LIVE_EVENTS = 100;
function topLikers() {
  return [...likerTotals.entries()].sort((a, b) => b[1] - a[1]).slice(0, 50)
    .map(([username, likes]) => ({ username, nickname: username, likes }));
}

// Server-side webhook targets. Secrets stay on the backend and never ship in the APK.
// Example: [{"url":"https://example.com/geozen","secret":"...","events":["gift","follow"]}]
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
    const events = Array.isArray(item.events) ? item.events.map(String) : ["*"];
    return { url: target.toString(), secret: String(item.secret || ""), events };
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
        process.stderr.write(`GEOZEN webhook rejected event (${response.status}) at ${new URL(target.url).host}\n`);
        return;
      }
    } catch (error) {
      if (attempt === 1) process.stderr.write(`GEOZEN webhook delivery failed: ${error?.message || "network error"}\n`);
    }
    if (attempt === 0) await new Promise(resolve => setTimeout(resolve, 500));
  }
}
function dispatchWebhooks(event) {
  const targets = webhookTargets.filter(target => target.events.includes("*") || target.events.includes(event.type));
  for (const target of targets) void deliverWebhook(target, event);
}

const CLOUDFLARE_RELAY_URL = String(process.env.GEOZEN_CLOUDFLARE_RELAY_URL || "").replace(/\/+$/, "");
const CLOUDFLARE_RELAY_SECRET = String(process.env.GEOZEN_CLOUDFLARE_RELAY_SECRET || "");
const LISTENER_CONTROL_URL = String(process.env.GEOZEN_LISTENER_CONTROL_URL || "").replace(/\/+$/, "");
let activeTikTokOpenId = String(process.env.GEOZEN_TIKTOK_OPEN_ID || "");
let activeTikTokUsername = "";
function emitRelayEvent(event, data) { io.emit(event, data); void publishCloudflareRelay(event, data); }

async function publishCloudflareRelay(event, data) {
  if (!CLOUDFLARE_RELAY_URL || CLOUDFLARE_RELAY_SECRET.length < 32 || !activeTikTokOpenId) return;
  try { await fetch(CLOUDFLARE_RELAY_URL + "/v1/internal/live/event", { method: "POST", headers: { "content-type": "application/json", authorization: "Bearer " + CLOUDFLARE_RELAY_SECRET }, body: JSON.stringify({ openId: activeTikTokOpenId, event, data }), signal: AbortSignal.timeout(5000) }); }
  catch (error) { process.stderr.write("Cloudflare relay bridge failed: " + (error?.message || "network error") + "\n"); }
}
function publishLiveEvent(type, data = {}) {
  const event = { id: crypto.randomUUID(), type, timestamp: Date.now(),
    username: data.username || "unknown", nickname: data.nickname || data.username || "Unknown",
    text: data.text || "", giftName: data.giftName || "",
    giftCount: Number(data.giftCount || 0), diamondCount: Number(data.diamondCount || 0),
    likeCount: Number(data.likeCount || 0), viewerCount: data.viewerCount ?? null, likeTotal: data.likeTotal ?? null };
  liveEvents.unshift(event);
  if (liveEvents.length > MAX_LIVE_EVENTS) liveEvents.length = MAX_LIVE_EVENTS;
  io.emit("live_event", event);
  void publishCloudflareRelay("live_event", event);
  dispatchWebhooks(event);
  if (type === "viewer" && event.viewerCount !== null) viewerCount = event.viewerCount;
  if (event.likeTotal !== null) likeTotal = event.likeTotal;
  if (type === "like") {
    const key = String(event.nickname || event.username || "unknown");
    if (key !== "unknown" && event.likeCount > 0) likerTotals.set(key, (likerTotals.get(key) || 0) + event.likeCount);
  }
  const stats = { viewerCount, likeTotal, topLikers: topLikers(), listener: listenerState, listenerUsername: activeTikTokUsername || null };
  io.emit("live_stats", stats);
  void publishCloudflareRelay("live_stats", stats);
}

function eventUser(data) {
  return { username: data?.user?.displayId || data?.user?.uniqueId || "unknown",
    nickname: data?.user?.nickname || data?.user?.displayId || "Unknown" };
}
function snapshot() {
  return { current, queue, events: liveEvents, stats: { viewerCount, likeTotal, topLikers: topLikers() }, listener: { state: listenerState, engine: "Euler Stream WebSocket", username: activeTikTokUsername || null, error: lastError || null } };
}
function broadcast() { const state = snapshot(); io.emit("queue_update", state); void publishCloudflareRelay("queue_update", state); }
function normalizeTrack(track, requester, query) {
  const trackId = String(track.id || "");
  return {
    id: crypto.randomUUID(), trackId, title: track.title || query,
    artist: track.user?.name || track.artist_name || "Audius artist",
    requester: requester || "GEOZEN", source: "audius",
    url: track.permalink || (trackId ? `https://audius.co/track/${trackId}` : ""),
    streamUrl: trackId ? `https://api.audius.co/v1/tracks/${encodeURIComponent(trackId)}/stream` : "",
    thumbnail: track.artwork?.["480x480"] || track.artwork?.["150x150"] || null,
    durationSeconds: Number(track.duration || 0)
  };
}
function addTrack(track) {
  if (queue.length + (current ? 1 : 0) >= MAX_QUEUE) return { ok: false, reason: "Antrean sudah penuh." };
  if ([current, ...queue].filter(Boolean).some(item =>
    (item.trackId && track.trackId && String(item.trackId) === String(track.trackId)) ||
    (item.id && track.id && String(item.id) === String(track.id))
  )) return { ok: false, reason: "Lagu sudah ada di antrean." };
  if (!current) current = track; else queue.push(track);
  broadcast();
  return { ok: true, state: snapshot() };
}
async function searchTrack(query, requester) {
  const clean = String(query || "").trim().slice(0, MAX_QUERY_LENGTH);
  if (!clean) throw new Error("Judul lagu belum diisi.");
  const endpoint = new URL("https://api.audius.co/v1/tracks/search");
  endpoint.searchParams.set("query", clean);
  endpoint.searchParams.set("limit", "8");
  endpoint.searchParams.set("sort_method", "relevant");
  const headers = { accept: "application/json" };
  if (process.env.AUDIOUS_API_KEY) headers["x-api-key"] = process.env.AUDIOUS_API_KEY;
  const response = await fetch(endpoint, { headers, signal: AbortSignal.timeout(10000) });
  if (!response.ok) throw new Error(`Audius search failed (${response.status}).`);
  const result = await response.json();
  return (Array.isArray(result.data) ? result.data : [])
    .filter(track => track.id && track.is_streamable !== false &&
      Number(track.duration || 0) > 0 && Number(track.duration || 0) <= MAX_TRACK_SECONDS)
    .map(track => normalizeTrack(track, requester, clean))
    .filter(track => track.streamUrl);
}

app.get("/health", (_req, res) => res.json({ ok: true, listener: listenerState, listenerEngine: "Euler Stream WebSocket", listenerUsername: activeTikTokUsername || null, relayLinked: Boolean(activeTikTokOpenId), queueSize: queue.length, hasCurrent: Boolean(current), lastError: lastError || null }));
app.post("/api/session/attach", async (req, res) => {
  let session;
  try {
    session = await resolveGeozenSession(String(req.headers.authorization || "").replace(/^Bearer\s+/i, ""));
  } catch {
    return res.status(503).json({ error: "session_validation_unavailable" });
  }
  if (!session) return res.status(401).json({ error: "unauthorized" });

  const configuredOpenId = String(process.env.GEOZEN_TIKTOK_OPEN_ID || "");
  if (configuredOpenId && configuredOpenId !== session.openId) {
    return res.status(403).json({ error: "account_mismatch" });
  }
  if (activeTikTokOpenId && activeTikTokOpenId !== session.openId) {
    return res.status(409).json({ error: "account_already_attached" });
  }
  activeTikTokOpenId = session.openId;
  for (const socket of io.sockets.sockets.values()) {
    if (socket.data.geozenSession?.openId && socket.data.geozenSession.openId !== session.openId) {
      socket.disconnect(true);
    }
  }
  return res.json({ ok: true });
});
app.post("/api/live/connect", async (req, res) => {
  let session;
  try {
    session = await resolveGeozenSession(String(req.headers.authorization || "").replace(/^Bearer\s+/i, ""));
  } catch {
    return res.status(503).json({ error: "session_validation_unavailable" });
  }
  if (!session) return res.status(401).json({ error: "unauthorized" });
  if (!LISTENER_CONTROL_URL) return res.status(503).json({ error: "listener_control_not_configured" });

  const username = String(req.body?.username || "").trim().replace(/^@/, "");
  if (!/^[A-Za-z0-9._]{2,24}$/.test(username)) return res.status(400).json({ error: "invalid_tiktok_username" });
  const configuredOpenId = String(process.env.GEOZEN_TIKTOK_OPEN_ID || "");
  if (configuredOpenId && configuredOpenId !== session.openId) return res.status(403).json({ error: "account_mismatch" });
  if (activeTikTokOpenId && activeTikTokOpenId !== session.openId) return res.status(409).json({ error: "another_account_is_using_listener" });

  try {
    const response = await fetch(LISTENER_CONTROL_URL + "/internal/connect", {
      method: "POST",
      headers: {
        authorization: `Bearer ${HOST_TOKEN}`,
        "content-type": "application/json",
        accept: "application/json"
      },
      body: JSON.stringify({ openId: session.openId, username }),
      signal: AbortSignal.timeout(8000)
    });
    const result = await response.json().catch(() => ({}));
    if (!response.ok) return res.status(response.status).json(result);
    activeTikTokOpenId = session.openId;
    activeTikTokUsername = username;
    if (listenerState === "waiting_for_native" || listenerState === "stopped") {
      listenerState = String(result.state || "connecting");
    }
    if (listenerState !== "error") lastError = "";
    const stats = { viewerCount, likeTotal, topLikers: topLikers(), listener: listenerState };
    emitRelayEvent("live_stats", stats);
    return res.status(response.status).json({ ...result, listener: listenerState });
  } catch {
    return res.status(503).json({ error: "listener_backend_unreachable" });
  }
});
app.post("/api/live/disconnect", async (req, res) => {
  let session;
  try {
    session = await resolveGeozenSession(String(req.headers.authorization || "").replace(/^Bearer\s+/i, ""));
  } catch {
    return res.status(503).json({ error: "session_validation_unavailable" });
  }
  if (!session) return res.status(401).json({ error: "unauthorized" });
  if (activeTikTokOpenId && activeTikTokOpenId !== session.openId) return res.status(403).json({ error: "account_mismatch" });
  if (!LISTENER_CONTROL_URL) return res.status(503).json({ error: "listener_control_not_configured" });

  try {
    const response = await fetch(LISTENER_CONTROL_URL + "/internal/disconnect", {
      method: "POST",
      headers: {
        authorization: `Bearer ${HOST_TOKEN}`,
        "content-type": "application/json",
        accept: "application/json"
      },
      body: JSON.stringify({ openId: session.openId }),
      signal: AbortSignal.timeout(8000)
    });
    const result = await response.json().catch(() => ({}));
    if (!response.ok) return res.status(response.status).json(result);
    activeTikTokUsername = "";
    listenerState = "stopped";
    const stats = { viewerCount, likeTotal, topLikers: topLikers(), listener: listenerState };
    emitRelayEvent("live_stats", stats);
    return res.json(result);
  } catch {
    return res.status(503).json({ error: "listener_backend_unreachable" });
  }
});
app.get("/api/state", requireHost, (_req, res) => res.json(snapshot()));
app.get("/api/events", requireHost, (req, res) => {
  const limit = Math.max(1, Math.min(100, Number(req.query.limit) || 50));
  res.json({ events: liveEvents.slice(0, limit), stats: { viewerCount, likeTotal }, listener: listenerState });
});
app.get("/api/search", requireHost, async (req, res) => {
  try { res.json({ results: await searchTrack(req.query.q, "host") }); }
  catch (error) { res.status(400).json({ error: error.message || "search_failed" }); }
});
app.post("/api/request", requireHost, async (req, res) => {
  try {
    const tracks = await searchTrack(req.body?.query, req.body?.requester || "host");
    if (!tracks.length) return res.status(404).json({ error: "no_search_results" });
    const result = addTrack(tracks[0]);
    res.status(result.ok ? 201 : 409).json(result.ok ? result : { error: result.reason });
  } catch (error) { res.status(400).json({ error: error.message || "request_failed" }); }
});
app.post("/api/skip", requireHost, (_req, res) => { current = queue.shift() || null; broadcast(); res.json(snapshot()); });
app.delete("/api/queue/:id", requireHost, (req, res) => { queue = queue.filter(item => item.id !== req.params.id); broadcast(); res.json(snapshot()); });
app.delete("/api/queue", requireHost, (_req, res) => { current = null; queue = []; broadcast(); res.json(snapshot()); });

app.post("/internal/relay/command", (req, res) => {
  const supplied = String(req.headers.authorization || "").replace(/^Bearer\s+/, "");
  const expected = String(process.env.GEOZEN_CLOUDFLARE_RELAY_SECRET || "");
  const a = Buffer.from(supplied); const b = Buffer.from(expected);
  if (!expected || a.length !== b.length || !crypto.timingSafeEqual(a, b)) return res.status(401).json({ error: "unauthorized" });
  if (!activeTikTokOpenId || String(req.body?.openId || "") !== activeTikTokOpenId) return res.status(403).json({ error: "account_mismatch" });
  const event = String(req.body?.event || "");
  if (event === "host_skip") current = queue.shift() || null;
  else if (event === "host_clear") { current = null; queue = []; }
  else if (event === "host_delete") queue = queue.filter(item => String(item.id) !== String(req.body?.data?.id ?? req.body?.data));
  else return res.status(400).json({ error: "unsupported_command" });
  broadcast(); res.json({ ok: true, snapshot: snapshot() });
});
io.on("connection", socket => {
  socket.emit("queue_update", snapshot());
  socket.emit("live_history", liveEvents.slice(0, 20));
  socket.emit("live_stats", { viewerCount, likeTotal, topLikers: topLikers(), listener: listenerState });
  socket.on("host_skip", () => { current = queue.shift() || null; broadcast(); });
  socket.on("host_delete", id => { queue = queue.filter(item => item.id !== String(id)); broadcast(); });
  socket.on("host_clear", () => { current = null; queue = []; broadcast(); });
});

async function processNativeComment(data) {
  const user = eventUser(data);
  const message = String(data.text || "").trim();
  if (!message) return;
  const requester = user.nickname || user.username || "viewer";
  const username = String(user.username || "").replace(/^@/, "").toLowerCase();
  const hostName = String(data.hostUsername || "").replace(/^@/, "").toLowerCase();
  const moderators = (process.env.GEOZEN_COMMAND_MODERATORS || "").split(",")
    .map(value => value.trim().replace(/^@/, "").toLowerCase()).filter(Boolean);
  const isFollower = data.user?.isFollower === true;
  const privileged = Boolean(data.user?.isLiveHost || data.user?.isModerator || data.user?.isAdmin ||
    (username && (username === hostName || moderators.includes(username) || isFollower)));
  const command = message.match(/^!(play|req|request|lagu|song|sr|skip|next|pause|resume|queue|np|nowplaying|clear|vol|volume|help)(?:\s+(.+))?$/i);
  if (!command) return;
  const action = command[1].toLowerCase();
  const argument = String(command[2] || "").trim();

  if (["play", "req", "request", "lagu", "song", "sr"].includes(action)) {
    if (!argument) {
      emitRelayEvent("song_request_rejected", { requester, query: "", reason: "Tulis judul lagu setelah command." });
      return;
    }
    const query = argument.slice(0, MAX_QUERY_LENGTH);
    try {
      const results = await searchTrack(query, requester);
      if (!results.length) {
        emitRelayEvent("song_request_rejected", { requester, query, reason: "Lagu tidak ditemukan atau durasinya tidak didukung." });
        return;
      }
      const result = addTrack(results[0]);
      if (!result.ok) emitRelayEvent("song_request_rejected", { requester, query, reason: result.reason });
      else emitRelayEvent("song_request_accepted", { requester, track: results[0] });
    } catch (error) {
      lastError = error.message || "search_failed";
      emitRelayEvent("song_request_rejected", { requester, query, reason: "Pencarian lagu gagal." });
    }
    return;
  }

  if (action === "queue") {
    io.emit("song_command_result", { requester, command: action, message: `Antrean berisi ${queue.length + (current ? 1 : 0)} lagu.`, state: snapshot() });
    return;
  }
  if (["np", "nowplaying"].includes(action)) {
    io.emit("song_command_result", { requester, command: action, message: current?.title || "Belum ada lagu yang dipilih.", state: snapshot() });
    return;
  }
  if (action === "help") {
    io.emit("song_command_result", { requester, command: action, message: "!play judul • !queue • !np • !skip • !pause • !resume • !vol 0-100 • !clear", state: snapshot() });
    return;
  }
  if (!privileged) {
    emitRelayEvent("song_request_rejected", { requester, query: message, reason: "Command kontrol hanya untuk host atau moderator yang terdaftar." });
    return;
  }
  if (["skip", "next"].includes(action)) {
    current = queue.shift() || null;
    broadcast();
    emitRelayEvent("song_control", { action: "skip", requester, state: snapshot() });
    return;
  }
  if (action === "clear") {
    current = null;
    queue = [];
    broadcast();
    emitRelayEvent("song_control", { action: "clear", requester, state: snapshot() });
    return;
  }
  if (action === "pause" || action === "resume") {
    emitRelayEvent("song_control", { action, requester });
    return;
  }
  if (["vol", "volume"].includes(action)) {
    const percent = Number(argument);
    if (!argument || !Number.isInteger(percent) || percent < 0 || percent > 100) {
      emitRelayEvent("song_request_rejected", { requester, query: message, reason: "Gunakan !vol 0 sampai 100." });
      return;
    }
    emitRelayEvent("song_control", { action: "volume", value: percent / 100, percent, requester });
  }
}

// Private server-to-server ingress for the JVM TikTokLiveJava worker.
app.post("/internal/native-status", (req, res) => {
  const supplied = String(req.headers.authorization || "").replace(/^Bearer\s+/i, "");
  if (!safeEqual(supplied, HOST_TOKEN)) return res.status(401).json({ error: "unauthorized" });
  const openId = String(req.body?.openId || "");
  const hostUsername = String(req.body?.hostUsername || "").replace(/^@/, "").slice(0, 80);
  const configuredOpenId = String(process.env.GEOZEN_TIKTOK_OPEN_ID || "");
  if (!openId || (configuredOpenId && configuredOpenId !== openId) ||
      (activeTikTokOpenId && activeTikTokOpenId !== openId) ||
      (activeTikTokUsername && hostUsername !== activeTikTokUsername)) {
    return res.status(403).json({ error: "account_mismatch" });
  }
  const state = String(req.body?.state || "");
  const allowed = new Set(["connecting", "connected", "reconnecting", "stopped", "error"]);
  if (!allowed.has(state)) return res.status(400).json({ error: "unsupported_listener_state" });
  activeTikTokOpenId = openId;
  listenerState = state;
  activeTikTokUsername = hostUsername || activeTikTokUsername;
  lastError = state === "error" ? String(req.body?.message || "TikTok listener error").slice(0, 500) : "";
  const stats = { viewerCount, likeTotal, topLikers: topLikers(), listener: listenerState, listenerUsername: activeTikTokUsername || null };
  emitRelayEvent("live_stats", stats);
  res.json({ ok: true, listener: listenerState });
});

app.post("/internal/native-event", async (req, res) => {
  const supplied = String(req.headers.authorization || "").replace(/^Bearer\s+/i, "");
  if (!safeEqual(supplied, HOST_TOKEN)) return res.status(401).json({ error: "unauthorized" });
  const body = req.body || {};
  const openId = String(body.openId || "");
  const hostUsername = String(body.hostUsername || "").replace(/^@/, "").slice(0, 80);
  const configuredOpenId = String(process.env.GEOZEN_TIKTOK_OPEN_ID || "");
  if (!openId || (configuredOpenId && configuredOpenId !== openId) ||
      (activeTikTokOpenId && activeTikTokOpenId !== openId) ||
      (activeTikTokUsername && hostUsername !== activeTikTokUsername)) {
    return res.status(403).json({ error: "account_mismatch" });
  }
  const type = String(body.type || "");
  const allowed = new Set(["comment", "gift", "gift_combo", "follow", "share", "join", "like", "viewer", "question", "subscribe", "emote"]);
  if (!allowed.has(type)) return res.status(400).json({ error: "unsupported_event" });
  const data = {
    username: String(body.username || "unknown").slice(0, 80),
    nickname: String(body.nickname || body.username || "Penonton").slice(0, 120),
    text: String(body.text || "").slice(0, 2000),
    giftName: String(body.giftName || "").slice(0, 120),
    giftCount: Math.max(0, Math.min(100000, Number(body.giftCount || 0))),
    diamondCount: Math.max(0, Math.min(10000000, Number(body.diamondCount || 0))),
    likeCount: Math.max(0, Math.min(10000000, Number(body.likeCount || 0))),
    likeTotal: Math.max(0, Math.min(100000000000, Number(body.likeTotal || 0))),
    viewerCount: Math.max(0, Math.min(100000000, Number(body.viewerCount || 0))),
    hostUsername
  };
  activeTikTokOpenId = openId;
  listenerState = "connected";
  lastError = "";
  publishLiveEvent(type, data);
  if (type === "comment") {
    await processNativeComment({ ...data, user: {
      displayId: data.username, uniqueId: data.username, nickname: data.nickname,
      isFollower: body.isFollower === true, isModerator: body.isModerator === true,
      isAdmin: body.isAdmin === true, isLiveHost: body.isLiveHost === true
    }});
  }
  res.json({ ok: true });
});

app.post("/api/native-event", async (req, res) => {
  const token = String(req.headers.authorization || "").replace(/^Bearer\s+/i, "");
  let session;
  try {
    session = await resolveGeozenSession(token);
  } catch {
    return res.status(503).json({ error: "session_validation_unavailable" });
  }
  if (!session) return res.status(401).json({ error: "unauthorized" });

  const body = req.body || {};
  const type = String(body.type || "");
  const allowed = new Set(["comment", "gift", "gift_combo", "follow", "share", "join", "like", "viewer", "question", "subscribe", "emote", "social"]);
  if (!allowed.has(type)) return res.status(400).json({ error: "unsupported_event" });
  const username = String(body.username || "unknown").slice(0, 80);
  const nickname = String(body.nickname || username).slice(0, 120);
  const data = {
    username, nickname,
    text: String(body.text || "").slice(0, 2000),
    giftName: String(body.giftName || "").slice(0, 120),
    giftCount: Math.max(0, Math.min(100000, Number(body.giftCount || 0))),
    diamondCount: Math.max(0, Math.min(10000000, Number(body.diamondCount || 0))),
    likeCount: Math.max(0, Math.min(10000000, Number(body.likeCount || 0))),
    likeTotal: Math.max(0, Math.min(100000000000, Number(body.likeTotal || 0))),
    viewerCount: Math.max(0, Math.min(100000000, Number(body.viewerCount || 0))),
    hostUsername: String(body.hostUsername || "").replace(/^@/, "").slice(0, 80)
  };
  const event = { ...data, type };
  activeTikTokOpenId = session.openId;
  listenerState = "connected";
  lastError = "";
  publishLiveEvent(type, data);
  if (type === "comment") {
    const commentData = { ...data, user: {
      displayId: username, uniqueId: username, nickname,
      isFollower: body.isFollower === true,
      isModerator: body.isModerator === true,
      isAdmin: body.isAdmin === true,
      isLiveHost: body.isLiveHost === true
    } };
    await processNativeComment(commentData);
  }
  res.json({ ok: true });
});

server.listen(PORT, () => {
  const address = server.address();
  const listeningPort = address && typeof address === "object" ? address.port : PORT;
  process.stdout.write("GEOZEN Song Request service listening on :" + listeningPort + "\n");
  listenerState = "waiting_for_native";
});
async function shutdown() {
  listenerState = "stopping";
  server.close(() => process.exit(0));
}
process.on("SIGINT", shutdown);
process.on("SIGTERM", shutdown);
