import test from "node:test";
import assert from "node:assert/strict";
import { GeozenLiveRoom } from "../src/index.js";

function createRoom() {
  const values = new Map();
  const broadcasts = [];
  const state = {
    storage: {
      async get(key) { return values.get(key); },
      async put(key, value) { values.set(key, structuredClone(value)); }
    },
    getWebSockets() { return []; },
    acceptWebSocket() {}
  };
  const room = new GeozenLiveRoom(state, {});
  room.broadcast = packet => broadcasts.push(packet);
  return {
    room, broadcasts,
    getSnapshot: () => values.get("snapshot"),
    getRelayIds: () => values.get("recentRelayIds")
  };
}

test("Durable Object ignores a retried relay packet with the same relayId", async () => {
  const { room, broadcasts, getSnapshot, getRelayIds } = createRoom();
  const packet = {
    openId: "open-id-one",
    event: "live_event",
    relayId: "relay-id-0001",
    data: { id: "live-event-0001", type: "comment", text: "hello" }
  };
  await room.applyPacket(packet, true);
  await room.applyPacket(packet, true);
  assert.equal(getSnapshot().events.length, 1);
  assert.equal(broadcasts.filter(item => item.event === "live_event").length, 1);
  assert.deepEqual(getRelayIds(), ["relay-id-0001"]);
  assert.equal(Object.hasOwn(getSnapshot(), "recentRelayIds"), false);
});

test("Durable Object deduplicates live_event IDs even when relay IDs are absent", async () => {
  const { room, broadcasts, getSnapshot } = createRoom();
  const packet = {
    openId: "open-id-one",
    event: "live_event",
    data: { id: "live-event-0002", type: "gift", giftName: "Rose" }
  };
  await room.applyPacket(packet, true);
  await room.applyPacket(packet, true);
  assert.equal(getSnapshot().events.length, 1);
  assert.equal(broadcasts.filter(item => item.event === "live_event").length, 1);
});
