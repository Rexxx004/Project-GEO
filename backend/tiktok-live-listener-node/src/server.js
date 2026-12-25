#!/usr/bin/env node
import http from "node:http";
import crypto from "node:crypto";
import { RelayEventQueue } from "./relay-queue.js";
import { TikTokLive, classifySocialAction } from "../../../vendor/tiktok-signer/packages/tiktok-live/dist/index.js";

const PORT = Number(process.env.GEOZEN_LISTENER_CONTROL_PORT || 8788);
const RELAY = String(process.env.GEOZEN_LIVE_RELAY_URL || "").replace(/\/+$/, "");
const TOKEN = String(process.env.GEOZEN_SONG_REQUEST_TOKEN || "");
const ACTIVE = new Map();
const configuredCapacity = Number(process.env.GEOZEN_LISTENER_MAX_CONCURRENT_LISTENERS ?? 10);
const MAX_ACTIVE = Number.isInteger(configuredCapacity)
  ? Math.max(1, Math.min(100, configuredCapacity))
  : 10;

if (!RELAY) throw new Error("GEOZEN_LIVE_RELAY_URL is required.");
if (TOKEN.length < 32) throw new Error("GEOZEN_SONG_REQUEST_TOKEN must contain at least 32 characters.");

function safeEqual(a, b) {
  const left = Buffer.from(String(a));
  const right = Buffer.from(String(b));
  return left.length === right.length && crypto.timingSafeEqual(left, right);
}

function json(res, status, body) {
  const data = Buffer.from(JSON.stringify(body));
  res.writeHead(status, { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" });
  res.end(data);
}

async function readBody(req) {
  const chunks = [];
  let size = 0;
  for await (const chunk of req) {
    size += chunk.length;
    if (size > 16 * 1024) throw new Error("body_too_large");
    chunks.push(chunk);
  }
  return JSON.parse(Buffer.concat(chunks).toString("utf8") || "{}");
}

function authorized(req) {
  return safeEqual("Bearer " + TOKEN, req.headers.authorization || "");
}

async function relay(path, body) {
  const response = await fetch(RELAY + path, {
    method: "POST",
    headers: { authorization: "Bearer " + TOKEN, "content-type": "application/json" },
    body: JSON.stringify(body),
    signal: AbortSignal.timeout(5000)
  });
  if (!response.ok) throw new Error("GEOZEN relay rejected " + path + " (HTTP " + response.status + ")");
}

function sendStatus(session, state, message = "") {
  session.state = state;
  void relay("/internal/native-status", {
    openId: session.openId, hostUsername: session.username, state, message
  }).catch(error => process.stderr.write("[ttl-live] status relay failed: " + error.message + "\n"));
}

function userFields(user = {}) {
  const username = String(user.uniqueId || user.displayId || user.nickname || "unknown").replace(/^@/, "");
  return { username, nickname: String(user.nickname || username || "Penonton") };
}

function forward(session, type, event, extra = {}) {
  session.lastEventAt = Date.now();
  session.lastEventType = type;
  session.eventCounts[type] = (session.eventCounts[type] || 0) + 1;
  const user = userFields(event?.user);
  const body = {
    type,
    eventId: crypto.randomUUID(),
    openId: session.openId,
    hostUsername: session.username,
    username: user.username,
    nickname: user.nickname,
    text: "",
    giftName: "",
    giftCount: 0,
    diamondCount: 0,
    likeCount: 0,
    likeTotal: null,
    viewerCount: null,
    ...extra
  };
  if (!session.relayQueue.enqueue(body)) {
    session.relayQueueRejected += 1;
    session.lastRelayError = "relay_queue_full";
    process.stderr.write("[ttl-live] event relay queue full; event rejected.\\n");
  }
}

function attachEvents(session, client) {
  client.on("connected", state => {
    session.connectedAt = session.connectedAt || Date.now();
    sendStatus(session, "connected", "TikTok LIVE terhubung dengan signer mandiri.");
  });
  client.on("reconnecting", info => sendStatus(session, "reconnecting",
    "Koneksi TikTok LIVE terputus; mencoba kembali (" + info.attempt + ")."));
  client.on("disconnected", info => {
    if (ACTIVE.get(session.openId) === session && !session.stopping) {
      sendStatus(session, "reconnecting", "WebSocket terputus (" + info.code + "); menunggu koneksi ulang.");
    }
  });
  client.on("error", error => {
    if (ACTIVE.get(session.openId) === session) {
      sendStatus(session, "error", String(error?.message || error).slice(0, 500));
    }
  });
  client.on("chat", event => {
    forward(session, "comment", event, { text: String(event.comment || "").slice(0, 2000) });
  });
  client.on("gift", event => {
    if (event.streakable && !event.repeatEnd) return;
    forward(session, event.streakable ? "gift_combo" : "gift", event, {
      giftName: String(event.giftName || "Gift"),
      giftCount: Number(event.repeatCount || 1),
      diamondCount: Number(event.diamondCount || 0)
    });
  });
  client.on("like", event => {
    forward(session, "like", event, {
      likeCount: Number(event.count || 0),
      likeTotal: Number(event.total || 0)
    });
  });
  client.on("member", event => {
    forward(session, "join", event, { text: "joined LIVE" });
  });
  client.on("social", event => {
    const classification = classifySocialAction(Number(event.action || 0));
    if (classification.kind !== "follow" && classification.kind !== "share") return;
    forward(session, classification.kind, event);
  });
  client.on("roomUser", event => {
    forward(session, "viewer", event, { viewerCount: Number(event.viewers || 0) });
  });
  client.on("emoteChat", event => {
    forward(session, "emote", event, { text: "[emote]" });
  });
  client.on("event", event => {
    session.lastWireEventAt = Date.now();
    session.lastWireEventMethod = String(event?.method || event?.type || "event").slice(0, 120);
  });
  client.on("unknown", event => {
    session.unknownEventCount += 1;
    session.lastUnknownMethod = String(event?.method || "unknown").slice(0, 120);
    session.lastWireEventAt = Date.now();
  });
}

function stopSession(session, message = "Pemantauan LIVE dihentikan.") {
  if (ACTIVE.get(session.openId) !== session) return;
  session.stopping = true;
  ACTIVE.delete(session.openId);
  try { session.client.disconnect(); } catch {}
  sendStatus(session, "stopped", message);
}

const server = http.createServer(async (req, res) => {
  const path = new URL(req.url || "/", "http://127.0.0.1").pathname;
  if (req.method === "GET" && path === "/health") {
    return json(res, 200, {
      ok: true, engine: "ttl-live / self-hosted QuickJS WebAssembly signer",
      configured: true, connections: ACTIVE.size, capacity: MAX_ACTIVE,
      capabilities: { receiveLiveEvents: true, sendHostChat: false },
      sessions: [...ACTIVE.values()].map(session => ({
        username: session.username, state: session.state,
        connectedAt: session.connectedAt || null,
        lastEventAt: session.lastEventAt || null,
        lastWireEventAt: session.lastWireEventAt || null,
        lastEventType: session.lastEventType || null,
        lastWireEventMethod: session.lastWireEventMethod || null,
        lastUnknownMethod: session.lastUnknownMethod || null,
        unknownEventCount: session.unknownEventCount || 0,
        eventCounts: session.eventCounts,
        relayQueue: session.relayQueue.metrics(),
        relayQueueRejected: session.relayQueueRejected,
        relayedEventCount: session.relayedEventCount,
        relayFailureCount: session.relayFailureCount,
        lastRelayError: session.lastRelayError || null,
        lastConnectError: session.lastConnectError || null
      }))
    });
  }
  if (!["/internal/connect", "/internal/disconnect", "/internal/heartbeat", "/internal/send-chat"].includes(path)) {
    return json(res, 404, { error: "not_found" });
  }
  if (req.method !== "POST") return json(res, 405, { error: "method_not_allowed" });
  if (!authorized(req)) return json(res, 401, { error: "unauthorized" });

  let body;
  try { body = await readBody(req); }
  catch { return json(res, 400, { error: "invalid_body" }); }

  const openId = String(body.openId || "");
  if (!/^[A-Za-z0-9_-]{4,128}$/.test(openId)) return json(res, 400, { error: "invalid_account" });
  const existing = ACTIVE.get(openId);

  if (path === "/internal/send-chat") {
    return json(res, 501, {
      error: "host_chat_publishing_not_implemented",
      detail: "The self-hosted ttl-live client receives public LIVE events only. Sending host chat requires a separate authenticated TikTok web session and a signed chat publisher.",
      requiresAuthenticatedTikTokSession: true
    });
  }

  if (path === "/internal/heartbeat") {
    if (!existing) return json(res, 404, { error: "listener_not_active" });
    existing.lastHeartbeatAt = Date.now();
    return json(res, 200, { ok: true });
  }

  if (path === "/internal/disconnect") {
    if (existing) stopSession(existing);
    return json(res, 200, { state: "stopped", connections: ACTIVE.size });
  }

  const username = String(body.username || "").trim().replace(/^@/, "");
  if (!/^[A-Za-z0-9._]{2,24}$/.test(username)) return json(res, 400, { error: "invalid_username" });
  if (existing) {
    if (existing.username.toLowerCase() !== username.toLowerCase()) {
      return json(res, 409, { error: "listener_account_conflict" });
    }
    existing.lastHeartbeatAt = Date.now();
    return json(res, 200, { state: existing.state, username, alreadyConnected: true });
  }

  if (ACTIVE.size >= MAX_ACTIVE) return json(res, 429, { error: "listener_capacity_reached", connections: ACTIVE.size, capacity: MAX_ACTIVE });

  const session = {
    openId, username, state: "connecting", lastHeartbeatAt: Date.now(),
    connectedAt: null, lastEventAt: null, lastWireEventAt: null,
    lastEventType: null, lastWireEventMethod: null, lastUnknownMethod: null,
    unknownEventCount: 0, eventCounts: Object.create(null), lastRelayError: null, lastConnectError: null,
    relayQueueRejected: 0, relayedEventCount: 0, relayFailureCount: 0,
    stopping: false, client: null
  };
  session.relayQueue = new RelayEventQueue({
    maxPending: 512,
    attempts: 3,
    retryDelayMs: 300,
    deliver: body => relay("/internal/native-event", body),
    onDelivered: () => { session.relayedEventCount += 1; session.lastRelayError = null; },
    onFailure: error => {
      session.relayFailureCount += 1;
      session.lastRelayError = String(error?.message || "relay_failed").slice(0, 500);
      process.stderr.write("[ttl-live] event relay failed after retries: " + session.lastRelayError + "\\n");
    }
  });
  const client = new TikTokLive("@" + username, {
    signingProduct: "frontier",
    fetchGifts: true,
    fetchRoomInfo: true,
    reconnect: { attempts: 100, initialMs: 2000, maxMs: 60000 },
    reconnectJitter: 0.2
  });
  session.client = client;
  ACTIVE.set(openId, session);
  attachEvents(session, client);
  sendStatus(session, "connecting", "Menghubungkan ke @" + username + " memakai signing mandiri.");
  const connectUntilLive = async () => {
    let attempt = 0;
    while (ACTIVE.get(openId) === session && !session.stopping) {
      try {
        await client.connect();
        if (ACTIVE.get(openId) === session) {
          session.connectedAt = session.connectedAt || Date.now();
          sendStatus(session, "connected", "TikTok LIVE terhubung dengan signer mandiri.");
        }
        return;
      } catch (error) {
        if (ACTIVE.get(openId) !== session || session.stopping) return;
        attempt += 1;
        const delayMs = Math.min(60_000, 5_000 * (2 ** Math.min(attempt - 1, 4)));
        session.lastConnectError = String(error?.message || error).slice(0, 500);
        sendStatus(
          session,
          "connecting",
          "Room TikTok belum siap atau koneksi awal gagal; percobaan ulang ke-" + attempt +
            " dalam " + Math.round(delayMs / 1000) + " detik."
        );
        await new Promise(resolve => setTimeout(resolve, delayMs));
      }
    }
  };
  void connectUntilLive();
  return json(res, 202, { state: "connecting", username, engine: "ttl-live" });
});

setInterval(() => {
  const now = Date.now();
  for (const session of ACTIVE.values()) {
    if (now - session.lastHeartbeatAt > 90_000) stopSession(session, "Monitor GEOZEN tidak mengirim heartbeat; listener dihentikan.");
  }
}, 30_000).unref();

server.listen(PORT, "0.0.0.0", () => {
  process.stdout.write("GEOZEN self-hosted TikTok LIVE listener listening on :" + PORT + " (ttl-live; no Euler API key).\n");
});

async function shutdown() {
  for (const session of [...ACTIVE.values()]) stopSession(session, "Backend GEOZEN sedang dimatikan.");
  server.close(() => process.exit(0));
}
process.on("SIGINT", shutdown);
process.on("SIGTERM", shutdown);
