import "dotenv/config";
import express from "express";
import http from "node:http";
import { Server } from "socket.io";
import { TikTokLiveConnection, WebcastEvent } from "tiktok-live-connector";
import ytSearch from "yt-search";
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
io.use((socket, next) => safeEqual(socket.handshake.auth?.token || "", HOST_TOKEN) ? next() : next(new Error("unauthorized")));

let queue = [];
let current = null;
let listener = null;
let listenerState = "disabled";
let lastError = "";
function snapshot() {
  return { current, queue, listener: { state: listenerState, username: TIKTOK_USERNAME || null, error: lastError || null } };
}
function broadcast() { io.emit("queue_update", snapshot()); }
function normalizeTrack(video, requester, query) {
  return {
    id: crypto.randomUUID(), title: video.title || query,
    artist: video.author?.name || "YouTube", requester: requester || "GEOZEN",
    source: "youtube", videoId: video.videoId, url: video.url,
    thumbnail: video.thumbnail || video.image || null, durationSeconds: Number(video.seconds || 0)
  };
}
function addTrack(track) {
  if (queue.length + (current ? 1 : 0) >= MAX_QUEUE) return { ok: false, reason: "Antrean sudah penuh." };
  if ([current, ...queue].filter(Boolean).some(item => item.videoId === track.videoId)) return { ok: false, reason: "Lagu sudah ada di antrean." };
  if (!current) current = track; else queue.push(track);
  broadcast();
  return { ok: true, state: snapshot() };
}
async function searchTrack(query, requester) {
  const clean = String(query || "").trim().slice(0, MAX_QUERY_LENGTH);
  if (!clean) throw new Error("Judul lagu belum diisi.");
  const result = await ytSearch(clean);
  return (result.videos || [])
    .filter(video => video.videoId && Number(video.seconds || 0) > 0 && Number(video.seconds || 0) <= MAX_TRACK_SECONDS)
    .slice(0, 8).map(video => normalizeTrack(video, requester, clean));
}

app.get("/health", (_req, res) => res.json({ ok: true, listener: listenerState, usernameConfigured: Boolean(TIKTOK_USERNAME), queueSize: queue.length, hasCurrent: Boolean(current), lastError: lastError || null }));
app.get("/api/state", requireHost, (_req, res) => res.json(snapshot()));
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
app.delete("/api/queue", requireHost, (_req, res) => { queue = []; broadcast(); res.json(snapshot()); });

io.on("connection", socket => {
  socket.emit("queue_update", snapshot());
  socket.on("host_skip", () => { current = queue.shift() || null; broadcast(); });
  socket.on("host_delete", id => { queue = queue.filter(item => item.id !== String(id)); broadcast(); });
  socket.on("host_clear", () => { queue = []; broadcast(); });
});

async function startTikTokListener() {
  if (!TIKTOK_USERNAME) { listenerState = "disabled"; return; }
  listenerState = "connecting";
  listener = new TikTokLiveConnection(TIKTOK_USERNAME);
  listener.on(WebcastEvent.CHAT, async data => {
    const message = String(data.comment || "").trim();
    const match = message.match(/^!(?:play|req|request|lagu|song|sr)\s+(.+)$/i);
    if (!match) return;
    const query = match[1].trim().slice(0, MAX_QUERY_LENGTH);
    const requester = data.user?.nickname || data.user?.uniqueId || "viewer";
    try {
      const results = await searchTrack(query, requester);
      if (!results.length) {
        io.emit("song_request_rejected", { requester, query, reason: "Lagu tidak ditemukan atau durasinya tidak didukung." });
        return;
      }
      const result = addTrack(results[0]);
      if (!result.ok) io.emit("song_request_rejected", { requester, query, reason: result.reason });
      else io.emit("song_request_accepted", { requester, track: results[0] });
    } catch (error) {
      lastError = error.message || "search_failed";
      io.emit("song_request_rejected", { requester, query, reason: "Pencarian lagu gagal." });
    }
  });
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
