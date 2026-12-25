import test from "node:test";
import assert from "node:assert/strict";
import { restartDelay } from "./process-supervisor-policy.mjs";

test("restart delay starts at two seconds and doubles", () => {
  assert.equal(restartDelay(1), 2_000);
  assert.equal(restartDelay(2), 4_000);
  assert.equal(restartDelay(3), 8_000);
});

test("restart delay is capped and invalid low attempts are safe", () => {
  assert.equal(restartDelay(0), 2_000);
  assert.equal(restartDelay(20), 30_000);
});
