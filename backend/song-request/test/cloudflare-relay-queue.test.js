import test from "node:test";
import assert from "node:assert/strict";
import { RelayEventQueue } from "../src/relay-queue.js";

test("Cloudflare relay packets remain ordered across transient retries", async () => {
  const delivered = [];
  const tries = new Map();
  const failures = [];
  const queue = new RelayEventQueue({
    attempts: 3,
    retryDelayMs: 0,
    deliver: async packet => {
      const count = (tries.get(packet.relayId) || 0) + 1;
      tries.set(packet.relayId, count);
      if (packet.relayId === "relay-1" && count === 1) throw new Error("HTTP 503");
      delivered.push(packet.relayId);
    },
    onFailure: error => failures.push(error.message)
  });
  queue.enqueue({ relayId: "relay-1" });
  queue.enqueue({ relayId: "relay-2" });
  await queue.idle();
  assert.deepEqual(delivered, ["relay-1", "relay-2"]);
  assert.equal(tries.get("relay-1"), 2);
  assert.equal(queue.metrics().delivered, 2);
  assert.deepEqual(failures, []);
});

test("Cloudflare relay queue is bounded and reports permanent failures", async () => {
  let release;
  const blocked = new Promise(resolve => { release = resolve; });
  const queue = new RelayEventQueue({
    maxPending: 1,
    attempts: 1,
    retryDelayMs: 0,
    deliver: async packet => {
      if (packet.relayId === "first") await blocked;
      else throw new Error("permanent failure");
    }
  });
  assert.equal(queue.enqueue({ relayId: "first" }), true);
  assert.equal(queue.enqueue({ relayId: "second" }), true);
  assert.equal(queue.enqueue({ relayId: "overflow" }), false);
  release();
  await queue.idle();
  assert.equal(queue.metrics().rejected, 1);
  assert.equal(queue.metrics().failed, 1);
});
