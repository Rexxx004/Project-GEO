import assert from "node:assert/strict";
import test from "node:test";
import worker from "../src/index.js";

const request = () => new Request("https://geozen.example/v1/tiktok/session", {
  headers: { authorization: `Bearer ${"s".repeat(40)}` }
});

test("expired sessions remain unauthorized", async () => {
  const env = {
    DB: {
      prepare() {
        return { bind() { return { first: async () => null }; } };
      }
    }
  };
  const response = await worker.fetch(request(), env);
  assert.equal(response.status, 401);
  assert.equal((await response.json()).error, "session_invalid");
});

test("session backend failures are not reported as expired sessions", async () => {
  const env = {
    DB: {
      prepare() {
        throw new Error("database unavailable");
      }
    }
  };
  const response = await worker.fetch(request(), env);
  assert.equal(response.status, 502);
  assert.equal((await response.json()).error, "session_check_failed");
});

test("legacy direct Euler token endpoint is removed", async () => {
  const response = await worker.fetch(new Request("https://geozen.example/v1/live/euler-token", {
    method: "POST",
    headers: { authorization: `Bearer ${"s".repeat(40)}` },
    body: "{}"
  }), {});
  assert.equal(response.status, 404);
  assert.equal((await response.json()).error, "not_found");
});

test("LIVE listener control requests are forwarded to the configured Node backend", async () => {
  const http = await import("node:http");
  const { once } = await import("node:events");
  const received = [];
  const server = http.createServer(async (req, res) => {
    let raw = "";
    for await (const chunk of req) raw += chunk;
    received.push({ path: req.url, authorization: req.headers.authorization, body: raw });
    res.writeHead(202, { "content-type": "application/json" });
    res.end(JSON.stringify({ state: "connecting" }));
  });
  server.listen(0, "127.0.0.1");
  await once(server, "listening");
  try {
    const base = `http://127.0.0.1:${server.address().port}`;
    for (const path of ["/api/live/connect", "/api/live/heartbeat", "/api/live/disconnect"]) {
      const response = await worker.fetch(new Request("https://geozen.example" + path, {
        method: "POST",
        headers: { authorization: "Bearer session-token", "content-type": "application/json" },
        body: "{}"
      }), { NODE_CONTROL_URL: base });
      assert.equal(response.status, 202);
      assert.deepEqual(await response.json(), { state: "connecting" });
    }
    assert.deepEqual(received.map(item => item.path), [
      "/api/live/connect", "/api/live/heartbeat", "/api/live/disconnect"
    ]);
    assert.ok(received.every(item => item.authorization === "Bearer session-token" && item.body === "{}"));
  } finally {
    await new Promise(resolve => server.close(resolve));
    server.closeAllConnections();
  }
});

test("LIVE listener control reports missing Node backend configuration", async () => {
  const response = await worker.fetch(new Request("https://geozen.example/api/live/connect", {
    method: "POST",
    headers: { authorization: "Bearer session-token" },
    body: "{}"
  }), {});
  assert.equal(response.status, 503);
  assert.equal((await response.json()).error, "node_control_not_configured");
});

