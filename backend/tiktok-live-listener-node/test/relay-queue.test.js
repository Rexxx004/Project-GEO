import test from "node:test";
import assert from "node:assert/strict";
import { RelayEventQueue } from "../src/relay-queue.js";

test("delivers events sequentially and preserves their order", async () => {
  const received = [];
  let active = 0;
  let maxActive = 0;
  const queue = new RelayEventQueue({
    retryDelayMs: 0,
    deliver: async value => {
      active += 1;
      maxActive = Math.max(maxActive, active);
      await new Promise(resolve => setTimeout(resolve, 3));
      received.push(value);
      active -= 1;
    }
  });
  assert.equal(queue.enqueue("comment-1"), true);
  assert.equal(queue.enqueue("gift-2"), true);
  assert.equal(queue.enqueue("like-3"), true);
  await queue.idle();
  assert.deepEqual(received, ["comment-1", "gift-2", "like-3"]);
  assert.equal(maxActive, 1);
  assert.equal(queue.metrics().delivered, 3);
});

test("retries transient relay failures before moving to the next event", async () => {
  const received = [];
  const attempts = new Map();
  const queue = new RelayEventQueue({
    attempts: 3,
    retryDelayMs: 0,
    deliver: async value => {
      const count = (attempts.get(value) || 0) + 1;
      attempts.set(value, count);
      if (value === "first" && count < 2) throw new Error("temporary 521");
      received.push(value);
    }
  });
  queue.enqueue("first");
  queue.enqueue("second");
  await queue.idle();
  assert.deepEqual(received, ["first", "second"]);
  assert.equal(attempts.get("first"), 2);
  assert.equal(queue.metrics().delivered, 2);
  assert.equal(queue.metrics().failed, 0);
});

test("bounds pending events and reports permanent delivery failure", async () => {
  let release;
  const blocked = new Promise(resolve => { release = resolve; });
  const failures = [];
  const queue = new RelayEventQueue({
    maxPending: 1,
    attempts: 1,
    retryDelayMs: 0,
    deliver: async value => {
      if (value === "blocked") await blocked;
      else throw new Error("permanent failure");
    },
    onFailure: error => failures.push(error.message)
  });
  assert.equal(queue.enqueue("blocked"), true);
  assert.equal(queue.enqueue("pending"), true);
  assert.equal(queue.enqueue("overflow"), false);
  release();
  await queue.idle();
  assert.deepEqual(failures, ["permanent failure"]);
  assert.equal(queue.metrics().rejected, 1);
  assert.equal(queue.metrics().delivered, 1);
  assert.equal(queue.metrics().failed, 1);
});
