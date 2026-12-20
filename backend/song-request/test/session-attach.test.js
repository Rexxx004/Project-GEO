import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import http from "node:http";
import { once } from "node:events";
import test from "node:test";

test("authenticated TikTok session attaches one account to the relay", async () => {
  const sessions = new Map([
    ["s".repeat(40), "open-id-one"],
    ["t".repeat(40), "open-id-two"]
  ]);
  const oauth = http.createServer((request, response) => {
    const token = String(request.headers.authorization || "").replace(/^Bearer\s+/, "");
    const openId = sessions.get(token);
    response.writeHead(openId ? 200 : 401, { "content-type": "application/json" });
    response.end(JSON.stringify(openId
      ? { connected: true, profile: { openId, displayName: "Test" } }
      : { connected: false }));
  });
  oauth.listen(0, "127.0.0.1");
  await once(oauth, "listening");
  const oauthPort = oauth.address().port;
  const listenerCalls = [];
  const listener = http.createServer(async (request, response) => {
    const body = JSON.parse(await new Promise(resolve => {
      let raw = "";
      request.setEncoding("utf8").on("data", chunk => { raw += chunk; }).on("end", () => resolve(raw));
    }));
    listenerCalls.push({ path: request.url, authorization: request.headers.authorization, body });
    response.writeHead(request.url.endsWith("/connect") ? 202 : 200, { "content-type": "application/json" });
    response.end(JSON.stringify({ state: request.url.endsWith("/connect") ? "connecting" : "stopped" }));
  });
  listener.listen(0, "127.0.0.1");
  await once(listener, "listening");
  const listenerPort = listener.address().port;
  const hostToken = "h".repeat(40);
  const child = spawn(process.execPath, ["src/server.js"], {
    env: {
      ...process.env,
      PORT: "0",
      GEOZEN_SONG_REQUEST_TOKEN: hostToken,
      GEOZEN_OAUTH_BASE_URL: `http://127.0.0.1:${oauthPort}`,
      GEOZEN_LISTENER_CONTROL_URL: `http://127.0.0.1:${listenerPort}`,
      GEOZEN_CLOUDFLARE_RELAY_URL: "",
      GEOZEN_CLOUDFLARE_RELAY_SECRET: "",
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
      if (port) {
        backendUrl = `http://127.0.0.1:${port}`;
        break;
      }
      if (child.exitCode !== null) throw new Error(`Backend exited before startup: ${output}`);
      await new Promise(resolve => setTimeout(resolve, 50));
    }
    assert.ok(backendUrl, `Backend did not start: ${output}`);

    const health = async () => (await fetch(`${backendUrl}/health`)).json();
    assert.equal((await health()).relayLinked, false);

    const attach = token => fetch(`${backendUrl}/api/session/attach`, {
      method: "POST",
      headers: { authorization: `Bearer ${token}` }
    });
    assert.equal((await attach("s".repeat(40))).status, 200);
    assert.equal((await health()).relayLinked, true);
    assert.equal((await attach("s".repeat(40))).status, 200);
    assert.equal((await attach("invalid")).status, 401);
    assert.equal((await attach("t".repeat(40))).status, 409);

    const connect = (token, username) => fetch(`${backendUrl}/api/live/connect`, {
      method: "POST",
      headers: { authorization: `Bearer ${token}`, "content-type": "application/json" },
      body: JSON.stringify({ username })
    });
    const connected = await connect("s".repeat(40), "@geozen_live");
    assert.equal(connected.status, 202);
    assert.equal((await connected.json()).listener, "connecting");
    assert.equal((await health()).listenerUsername, "geozen_live");
    assert.equal((await connect("s".repeat(40), "bad username")).status, 400);
    assert.equal((await connect("t".repeat(40), "second_account")).status, 409);

    const disconnected = await fetch(`${backendUrl}/api/live/disconnect`, {
      method: "POST",
      headers: { authorization: `Bearer ${"s".repeat(40)}` }
    });
    assert.equal(disconnected.status, 200);
    assert.equal((await disconnected.json()).state, "stopped");
    assert.deepEqual(listenerCalls.map(call => call.path), ["/internal/connect", "/internal/disconnect"]);
    assert.ok(listenerCalls.every(call => call.authorization === `Bearer ${hostToken}`));
    assert.equal(listenerCalls[0].body.openId, "open-id-one");
    assert.equal(listenerCalls[0].body.username, "geozen_live");
  } finally {
    if (child.exitCode === null) {
      const exited = once(child, "exit");
      child.kill("SIGTERM");
      await exited;
    }
    await Promise.all([oauth, listener].map(server => new Promise(resolve => {
      server.close(resolve);
      server.closeAllConnections();
    })));
  }
});
