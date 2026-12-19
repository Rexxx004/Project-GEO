import "dotenv/config";
import express from "express";
import http from "node:http";
import { Server } from "socket.io";
import { TikTokLiveConnection, WebcastEvent } from "tiktok-live-connector";
import crypto from "node:crypto";

const PORT = Number(process.env.PORT || 8787);
const TIKTOK_USERNAME = (process.env.TIKTOK_USERNAME || "").replace(/^@/, "").trim();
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
const server = http.createServer(app);
const io = new Server(server, { cors: { origin: allowedOrigins.length ? allowedOrigins : false, methods: ["GET", "POST"] } });
// Android clients authenticate with a short-lived GEOZEN OAuth session token.
io.use(async (socket, next) => {
  const token = String(socket.handshake.auth?.token || "");
  if (safeEqual(token, HOST_TOKEN)) return next();
  const oauthBase = String(process.env.GEOZEN_OAUTH_BASE_URL || "").replace(/\/+$/, "");
  if (!oauthBase || token.length < 32 || token.length > 256) return next(new Error("unauthorized"));
  try {
    const response = await fetch(oauthBase + "/v1/tiktok/session", {
      method: "GET",
      headers: { authorization: `Bearer ${token}`, accept: "application/json" },
      signal: AbortSignal.timeout(5000)
    });
    if (!response.ok) return next(new Error("unauthorized"));
    const session = await response.json();
    if (session?.connected !== true || !session?.profile?.openId) return next(new Error("unauthorized"));
    socket.data.geozenSession = { openId: String(session.profile.openId), displayName: String(session.profile.displayName || "") };
    return next();
  } catch {
    return next(new Error("session_validation_unavailable"));
  }
});

let queue = [];
let current = null;
let listener = null;
let listenerState = "disabled";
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
const TIKTOK_OPEN_ID = String(process.env.GEOZEN_TIKTOK_OPEN_ID || "");
function emitRelayEvent(event, data) { io.emit(event, data); void publishCloudflareRelay(event, data); }

async function publishCloudflareRelay(event, data) {
  if (!CLOUDFLARE_RELAY_URL || CLOUDFLARE_RELAY_SECRET.length < 32 || !TIKTOK_OPEN_ID) return;
  try { await fetch(CLOUDFLARE_RELAY_URL + "/v1/internal/live/event", { method: "POST", headers: { "content-type": "application/json", authorization: "Bearer " + CLOUDFLARE_RELAY_SECRET }, body: JSON.stringify({ openId: TIKTOK_OPEN_ID, event, data }), signal: AbortSignal.timeout(5000) }); }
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
  if (type === "like") {
    if (event.likeTotal !== null) likeTotal = event.likeTotal;
    const key = String(event.nickname || event.username || "unknown");
    if (key !== "unknown" && event.likeCount > 0) likerTotals.set(key, (likerTotals.get(key) || 0) + event.likeCount);
  }
  const stats = { viewerCount, likeTotal, topLikers: topLikers(), listener: listenerState };
  io.emit("live_stats", stats);
  void publishCloudflareRelay("live_stats", stats);
}

function eventUser(data) {
  return { username: data?.user?.displayId || data?.user?.uniqueId || "unknown",
    nickname: data?.user?.nickname || data?.user?.displayId || "Unknown" };
}
function snapshot() {
  return { current, queue, events: liveEvents, stats: { viewerCount, likeTotal, topLikers: topLikers() }, listener: { state: listenerState, username: TIKTOK_USERNAME || null, error: lastError || null } };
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

app.get("/health", (_req, res) => res.json({ ok: true, listener: listenerState, usernameConfigured: Boolean(TIKTOK_USERNAME), queueSize: queue.length, hasCurrent: Boolean(current), lastError: lastError || null }));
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
  if (!TIKTOK_OPEN_ID || String(req.body?.openId || "") !== TIKTOK_OPEN_ID) return res.status(403).json({ error: "account_mismatch" });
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

async function startTikTokListener() {
  if (!TIKTOK_USERNAME) { listenerState = "disabled"; return; }
  listenerState = "connecting";
  listener = new TikTokLiveConnection(TIKTOK_USERNAME, { enableExtendedGiftInfo: true });
  listener.on(WebcastEvent.CHAT, async data => {
    const user = eventUser(data);
    const message = String(data.content || data.comment || "").trim();
    publishLiveEvent("comment", { ...user, text: message });
    const requester = user.nickname || user.username || "viewer";
    const username = String(user.username || "").replace(/^@/, "").toLowerCase();
    const hostName = TIKTOK_USERNAME.toLowerCase();
    const moderators = (process.env.GEOZEN_COMMAND_MODERATORS || "").split(",")
      .map(value => value.trim().replace(/^@/, "").toLowerCase()).filter(Boolean);
    const isFollower = data.user?.isFollower === true;
    const privileged = Boolean(username && (username === hostName || moderators.includes(username) || isFollower));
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

    if (["queue"].includes(action)) {
      io.emit("song_command_result", { requester, command: action, message: `Antrean berisi ${queue.length + (current ? 1 : 0)} lagu.`, state: snapshot() });
      return;
    }
    if (["np", "nowplaying"].includes(action)) {
      const title = current?.title || "Belum ada lagu yang dipilih.";
      io.emit("song_command_result", { requester, command: action, message: title, state: snapshot() });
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
  });
  listener.on(WebcastEvent.GIFT, data => {
    // Streakable gifts emit multiple progress updates. Wait for repeatEnd so
    // the overlay shows one completed gift event instead of alerting each tick.
    const giftType = Number(data.gift?.type ?? data.giftType ?? 0);
    const isStreakGift = giftType === 1;
    if (isStreakGift && data.repeatEnd === false) return;

    const user = eventUser(data);
    publishLiveEvent("gift", { ...user,
      giftName: data.gift?.name || data.extendedGiftInfo?.name || data.giftDetails?.giftName || data.giftName || String(data.giftId || "Gift"),
      giftCount: Number(data.repeatCount || data.count || 1),
      diamondCount: Number(data.gift?.diamondCount || data.extendedGiftInfo?.diamondCount || data.giftDetails?.diamondCount || data.diamondCount || 0) });
  });
  listener.on(WebcastEvent.FOLLOW, data => publishLiveEvent("follow", eventUser(data)));
  listener.on(WebcastEvent.SHARE, data => publishLiveEvent("share", eventUser(data)));
  listener.on(WebcastEvent.MEMBER, data => publishLiveEvent("join", { ...eventUser(data), text: "bergabung ke LIVE" }));
  listener.on(WebcastEvent.LIKE, data => publishLiveEvent("like", {
    ...eventUser(data), text: String(data.count || ""), likeCount: Number(data.count || 0), likeTotal: Number(data.total || 0)
  }));
  listener.on(WebcastEvent.ROOM_USER, data => publishLiveEvent("viewer", { username: "TikTok LIVE", nickname: "Statistik penonton", viewerCount: Number(data.total ?? data.totalUser ?? 0) }));
  listener.on(WebcastEvent.QUESTION_NEW, data => {
    const question = data.data || data;
    publishLiveEvent("question", { username: question.user?.displayId || "unknown", nickname: question.user?.nickname || question.user?.displayId || "Unknown", text: question.content || "" });
  });
  listener.on(WebcastEvent.SUBSCRIBE, data => publishLiveEvent("subscribe", { ...eventUser(data), text: "berlangganan" }));
  listener.on(WebcastEvent.EMOTE, data => publishLiveEvent("emote", { ...eventUser(data), text: "mengirim emote" }));
  listener.on(WebcastEvent.SOCIAL, data => publishLiveEvent("social", { ...eventUser(data), text: String(data.action || data.shareType || "aktivitas sosial") }));
  listener.on("error", error => { lastError = error?.message || "TikTok listener error"; listenerState = "error"; broadcast(); });
  try {
    await listener.connect();
    listenerState = "connected";
    lastError = "";
  } catch (error) {
    listenerState = "error";
    lastError = error?.message || "TikTok connection failed";
  }
  broadcast();
}
server.listen(PORT, async () => {
  process.stdout.write("GEOZEN Song Request service listening on :" + PORT + "\n");
  await startTikTokListener();
});
async function shutdown() {
  listenerState = "stopping";
  try { await listener?.disconnect(); } catch {}
  server.close(() => process.exit(0));
}
process.on("SIGINT", shutdown);
process.on("SIGTERM", shutdown);
