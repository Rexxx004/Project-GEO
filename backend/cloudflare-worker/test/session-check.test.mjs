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

test("Euler credential requests report session backend failures as temporary", async () => {
  const env = {
    EULER_API_KEY: "test-key",
    DB: {
      prepare() {
        throw new Error("database unavailable");
      }
    }
  };
  const response = await worker.fetch(new Request("https://geozen.example/v1/live/euler-token", {
    method: "POST",
    headers: { authorization: `Bearer ${"s".repeat(40)}` },
    body: "{}"
  }), env);
  assert.equal(response.status, 502);
  assert.equal((await response.json()).error, "session_validation_failed");
});
