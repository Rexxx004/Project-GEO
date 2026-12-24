import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import http from "node:http";
import { once } from "node:events";
import test from "node:test";

test("multiple authenticated TikTok accounts get isolated LIVE listener sessions", async () => {
  const sessions = new Map([
    ["s".repeat(40), { openId: "open-id-one", username: "geozen_live" }],
    ["t".repeat(40), { openId: "open-id-two", username: "second_account" }]
  ]);
  const oauth = http.createServer((request, response) => {
    const token = String(request.headers.authorization || "").replace(/^Bearer\s+/, "");
    const profile = sessions.get(token);
    response.writeHead(profile ? 200 : 401, { "content-type": "application/json" });
    response.end(JSON.stringify(profile
      ? { connected: true, profile: { ...profile, displayName: "Test" } }
      : { connected: false }));
  });
  oauth.listen(0, "127.0.0.1");
  await once(oauth, "listening");

  const listenerCalls = [];
  const listener = http.createServer(async (request, response) => {
    let raw = "";
    request.setEncoding("utf8").on("data", chunk => { raw += chunk; });
    await once(request, "end");
    const body = raw ? JSON.parse(raw) : {};
    listenerCalls.push({ path: request.url, authorization: request.headers.authorization, body });
    if (request.url === "/health") {
      response.writeHead(200, { "content-type": "application/json" });
      response.end(JSON.stringify({
        ok: true, engine: "ttl-live",
        sessions: [
          { username: "geozen_live", state: "connected", lastWireEventAt: 123, relayedEventCount: 7, relayFailureCount: 0 },
          { username: "second_account", state: "connecting", lastWireEventAt: null, relayedEventCount: 0, relayFailureCount: 0 }
        ]
      }));
      return;
    }
    const status = request.url.endsWith("/connect") ? 202 : 200;
    response.writeHead(status, { "content-type": "application/json" });
    if (request.url.endsWith("/send-chat")) {
      response.end(JSON.stringify({ ok: true, accepted: true, message: "chat accepted" }));
    } else {
      response.end(JSON.stringify({ state: request.url.endsWith("/connect") ? "connecting" : "stopped" }));
    }
  });
  listener.listen(0, "127.0.0.1");
  await once(listener, "listening");

  const audius = http.createServer((request, response) => {
    const url = new URL(request.url, "http://127.0.0.1");
    if (url.pathname !== "/v1/tracks/search" || url.searchParams.get("query") !== "requested song") {
      response.writeHead(404, { "content-type": "application/json" });
      response.end(JSON.stringify({ error: "not_found" }));
      return;
    }
    response.writeHead(200, { "content-type": "application/json" });
    response.end(JSON.stringify({ data: [{
      id: "audius-track-1",
      title: "Requested Song",
      user: { name: "Test Artist" },
      is_streamable: true,
      duration: 180,
      artwork: { "480x480": "https://example.com/cover.jpg" }
    }] }));
  });
  audius.listen(0, "127.0.0.1");
  await once(audius, "listening");

  const relayPackets = [];
  const relay = http.createServer(async (request, response) => {
    let raw = "";
    request.setEncoding("utf8").on("data", chunk => { raw += chunk; });
    await once(request, "end");
    relayPackets.push({ path: request.url, authorization: request.headers.authorization, body: JSON.parse(raw || "{}") });
    response.writeHead(204);
    response.end();
  });
  relay.listen(0, "127.0.0.1");
  await once(relay, "listening");

  const oauthPort = oauth.address().port;
  const listenerPort = listener.address().port;
  const relayPort = relay.address().port;
  const hostToken = "h".repeat(40);
  const relaySecret = "r".repeat(40);
  const child = spawn(process.execPath, ["src/server.js"], {
    env: {
      ...process.env,
      PORT: "0",
      GEOZEN_SONG_REQUEST_TOKEN: hostToken,
      GEOZEN_OAUTH_BASE_URL: `http://127.0.0.1:${oauthPort}`,
      GEOZEN_LISTENER_CONTROL_URL: `http://127.0.0.1:${listenerPort}`,
      GEOZEN_CLOUDFLARE_RELAY_URL: `http://127.0.0.1:${relayPort}`,
      GEOZEN_CLOUDFLARE_RELAY_SECRET: relaySecret,
      GEOZEN_AUDIOUS_API_BASE_URL: `http://127.0.0.1:${audius.address().port}/v1`,
      GEOZEN_LISTENER_MAX_CONCURRENT_LISTENERS: "2",
      GEOZEN_TIKTOK_OPEN_ID: ""
    },
    stdio: ["ignore", "pipe", "pipe"]
  });
  let output = "";
  child.stdout.setEncoding("utf8").on("data", chunk => { output += chunk; });
  child.stderr.setEncoding("utf8").on("data", chunk => { output += chunk; });

  try {
    let backendUrl;
    for (let attempt = 0; attempt < 100 && !backendUrl; attempt++) {
      const port = output.match(/listening on :(\d+)/)?.[1];
      if (port) backendUrl = `http://127.0.0.1:${port}`;
      else {
        if (child.exitCode !== null) throw new Error(`Backend exited before startup: ${output}`);
        await new Promise(resolve => setTimeout(resolve, 50));
      }
    }
    assert.ok(backendUrl, `Backend did not start: ${output}`);
    const headers = token => ({ authorization: `Bearer ${token}` });
    const health = async () => (await fetch(`${backendUrl}/health`)).json();
    const attach = token => fetch(`${backendUrl}/api/session/attach`, { method: "POST", headers: headers(token) });
    const connect = token => fetch(`${backendUrl}/api/live/connect`, { method: "POST", headers: headers(token) });
    const disconnect = token => fetch(`${backendUrl}/api/live/disconnect`, { method: "POST", headers: headers(token) });
    const heartbeat = token => fetch(`${backendUrl}/api/live/heartbeat`, { method: "POST", headers: headers(token) });
    const diagnostics = token => fetch(`${backendUrl}/api/live/diagnostics`, { headers: headers(token) });
    const sendChat = (token, text) => fetch(`${backendUrl}/api/live/send-chat`, {
      method: "POST",
      headers: { ...headers(token), "content-type": "application/json" },
      body: JSON.stringify({ text })
    });
    const sendStatus = (openId, hostUsername, state) => fetch(`${backendUrl}/internal/native-status`, {
      method: "POST",
      headers: { authorization: `Bearer ${hostToken}`, "content-type": "application/json" },
      body: JSON.stringify({ openId, hostUsername, state, message: "test" })
    });

    assert.equal((await attach("s".repeat(40))).status, 200);
    assert.equal((await attach("t".repeat(40))).status, 200);
    assert.equal((await attach("invalid")).status, 401);

    const first = await connect("s".repeat(40));
    assert.equal(first.status, 202);
    assert.equal((await first.json()).listener, "connecting");
    const second = await connect("t".repeat(40));
    assert.equal(second.status, 202);
    assert.equal((await second.json()).listener, "connecting");
    assert.equal((await health()).activeListeners, 2);

    const firstDiagnostics = await diagnostics("s".repeat(40));
    assert.equal(firstDiagnostics.status, 200);
    const firstDiagnosticsBody = await firstDiagnostics.json();
    assert.equal(firstDiagnosticsBody.ok, true);
    assert.equal(firstDiagnosticsBody.active, true);
    assert.equal(firstDiagnosticsBody.session.username, "geozen_live");
    assert.equal(firstDiagnosticsBody.session.lastWireEventAt, 123);
    assert.equal(firstDiagnosticsBody.session.relayedEventCount, 7);
    assert.equal((await diagnostics("invalid")).status, 401);

    assert.equal((await heartbeat("s".repeat(40))).status, 200);
    assert.equal((await heartbeat("t".repeat(40))).status, 200);
    
    const hostChat = await sendChat("s".repeat(40), "Pesan dari host GEOZEN");
    assert.equal(hostChat.status, 200);
    assert.equal((await hostChat.json()).accepted, true);
    const chatCall = listenerCalls.find(call => call.path === "/internal/send-chat");
    assert.ok(chatCall, "Host comment must be forwarded to the TikTok listener.");
    assert.equal(chatCall.authorization, "Bearer " + hostToken);
    assert.deepEqual(chatCall.body, { openId: "open-id-one", text: "Pesan dari host GEOZEN" });
    assert.equal((await sendChat("invalid", "nope")).status, 401);
    assert.equal((await sendChat("s".repeat(40), "   ")).status, 400);

    const sendEvent = async (token, hostUsername, text, roles = {}) => fetch(`${backendUrl}/internal/native-event`, {
      method: "POST",
      headers: { authorization: `Bearer ${hostToken}`, "content-type": "application/json" },
      body: JSON.stringify({ openId: sessions.get(token).openId, hostUsername, type: "comment", username: "viewer", nickname: "Viewer", text, ...roles })
    });
    assert.equal((await sendEvent("s".repeat(40), "geozen_live", "hello one")).status, 200);
    assert.equal((await sendEvent("t".repeat(40), "second_account", "hello two")).status, 200);
    const duplicateEvent = async () => fetch(`${backendUrl}/internal/native-event`, {
      method: "POST",
      headers: { authorization: `Bearer ${hostToken}`, "content-type": "application/json" },
      body: JSON.stringify({
        openId: "open-id-one", hostUsername: "geozen_live", type: "comment",
        username: "viewer", nickname: "Viewer", text: "idempotent event", eventId: "event-id-unique-001"
      })
    });
    assert.equal((await duplicateEvent()).status, 200);
    const duplicateResponse = await duplicateEvent();
    assert.equal(duplicateResponse.status, 200);
    assert.equal((await duplicateResponse.json()).duplicate, true);
    await new Promise(resolve => setTimeout(resolve, 120));
    const idempotentPackets = relayPackets.filter(packet =>
      packet.path === "/v1/internal/live/event" && packet.body.event === "live_event" &&
      packet.body.openId === "open-id-one" && packet.body.data.text === "idempotent event");
    assert.equal(idempotentPackets.length, 1, "retried listener events must not be broadcast twice");
    const eventPackets = relayPackets.filter(packet =>
      packet.path === "/v1/internal/live/event" && packet.body.event === "live_event" &&
      ["hello one", "hello two"].includes(packet.body.data.text));
    assert.deepEqual(eventPackets.map(packet => packet.body.openId).sort(), ["open-id-one", "open-id-two"]);
    assert.ok(eventPackets.every(packet => packet.authorization === `Bearer ${relaySecret}`));
    assert.equal(eventPackets.find(packet => packet.body.openId === "open-id-one").body.data.text, "hello one");
    assert.equal(eventPackets.find(packet => packet.body.openId === "open-id-two").body.data.text, "hello two");

    const sendTypedEvent = (token, hostUsername, type, fields = {}) => fetch(`${backendUrl}/internal/native-event`, {
      method: "POST",
      headers: { authorization: `Bearer ${hostToken}`, "content-type": "application/json" },
      body: JSON.stringify({
        openId: sessions.get(token).openId, hostUsername, type,
        username: "viewer", nickname: "Viewer", ...fields
      })
    });
    for (const [type, fields] of [
      ["gift", { giftName: "Rose", diamondCount: 1, giftCount: 1 }],
      ["follow", {}],
      ["like", { likeCount: 5, likeTotal: 5 }],
      ["share", {}],
      ["join", {}]
    ]) {
      assert.equal((await sendTypedEvent("s".repeat(40), "geozen_live", type, fields)).status, 200);
    }
    await new Promise(resolve => setTimeout(resolve, 120));
    const forwardedTypes = relayPackets.filter(packet => packet.path === "/v1/internal/live/event" &&
      packet.body.event === "live_event" && packet.body.openId === "open-id-one")
      .map(packet => packet.body.data.type);
    for (const type of ["gift", "follow", "like", "share", "join"]) {
      assert.ok(forwardedTypes.includes(type), `${type} event should reach the LIVE relay.`);
    }

    // Viewer commands remain available, but follower status alone never grants host controls.
    assert.equal((await sendEvent("s".repeat(40), "geozen_live", "!skip", { isFollower: true })).status, 200);
    assert.equal((await sendEvent("s".repeat(40), "geozen_live", "!queue")).status, 200);
    assert.equal((await sendEvent("s".repeat(40), "geozen_live", "!skip", { isModerator: true })).status, 200);
    assert.equal((await sendEvent("s".repeat(40), "geozen_live", "!play requested song")).status, 200);
    await new Promise(resolve => setTimeout(resolve, 250));
    const commandPackets = relayPackets.filter(packet => packet.path === "/v1/internal/live/event" &&
      ["song_request_accepted", "song_request_rejected", "song_command_result", "song_control"].includes(packet.body.event));
    assert.ok(commandPackets.some(packet => packet.body.event === "song_request_rejected" &&
      packet.body.data.reason.includes("host atau moderator")));
    assert.ok(commandPackets.some(packet => packet.body.event === "song_command_result" &&
      packet.body.data.command === "queue"));
    const acceptedRequest = commandPackets.find(packet => packet.body.event === "song_request_accepted");
    assert.ok(acceptedRequest, "A real !play comment should be searched and accepted.");
    assert.equal(acceptedRequest.body.data.track.title, "Requested Song");
    const requestedQueue = relayPackets.find(packet => packet.path === "/v1/internal/live/event" &&
      packet.body.event === "queue_update" && packet.body.data.current?.trackId === "audius-track-1");
    assert.ok(requestedQueue, "The requested song must reach the authoritative LIVE queue.");
    assert.ok(requestedQueue.body.data.current.streamUrl.startsWith(`http://127.0.0.1:${audius.address().port}/v1/tracks/`));
    // Skip changes the authoritative backend queue. A second local skip event
    // would advance Android twice after it receives the queue_update snapshot.
    assert.ok(relayPackets.some(packet => packet.path === "/v1/internal/live/event" &&
      packet.body.event === "queue_update" && packet.body.openId === "open-id-one"));
    assert.ok(!commandPackets.some(packet => packet.body.event === "song_control" &&
      packet.body.data.action === "skip"));

    // TikTok LIVE ending can close a JVM listener before the next heartbeat arrives.
    assert.equal((await sendStatus("open-id-one", "geozen_live", "stopped")).status, 200);
    assert.equal((await health()).activeListeners, 1);
    assert.equal((await heartbeat("s".repeat(40))).status, 409);
    assert.equal((await heartbeat("t".repeat(40))).status, 200);
    const stoppedState = await fetch(`${backendUrl}/api/state?openId=open-id-one`, { headers: headers(hostToken) });
    assert.equal((await stoppedState.json()).listener.state, "stopped");

    assert.equal((await disconnect("t".repeat(40))).status, 200);
    assert.equal((await health()).activeListeners, 0);

    const connectCalls = listenerCalls.filter(call => call.path === "/internal/connect");
    const disconnectCalls = listenerCalls.filter(call => call.path === "/internal/disconnect");
    const heartbeatCalls = listenerCalls.filter(call => call.path === "/internal/heartbeat");
    assert.equal(connectCalls.length, 2);
    assert.equal(disconnectCalls.length, 1);
    assert.ok(heartbeatCalls.length >= 2);
    assert.ok(listenerCalls.filter(call => call.path !== "/health").every(call => call.authorization === `Bearer ${hostToken}`));
    assert.deepEqual(connectCalls.map(call => [call.body.openId, call.body.username]).sort(), [
      ["open-id-one", "geozen_live"], ["open-id-two", "second_account"]
    ].sort());
  } finally {
    if (child.exitCode === null) {
      const exited = once(child, "exit");
      child.kill("SIGTERM");
      await exited;
    }
    await Promise.all([oauth, listener, relay, audius].map(server => new Promise(resolve => {
      server.close(resolve);
      server.closeAllConnections();
    })));
  }
});
