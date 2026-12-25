#!/usr/bin/env node
import { spawn } from "node:child_process";
import { createWriteStream, mkdirSync } from "node:fs";
import path from "node:path";
import process from "node:process";
import { fileURLToPath } from "node:url";
import { restartDelay } from "./process-supervisor-policy.mjs";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const nodePort = Number(process.env.PORT || process.env.GEOZEN_NODE_PORT || 8787);
const listenerPort = Number(process.env.GEOZEN_LISTENER_CONTROL_PORT || 8788);
const nodeLog = process.env.GEOZEN_NODE_LOG || "/tmp/geozen-node.log";
const listenerLog = process.env.GEOZEN_LISTENER_LOG || "/tmp/geozen-listener.log";

for (const file of [nodeLog, listenerLog]) mkdirSync(path.dirname(file), { recursive: true });

function makeService(name, entry, cwd, healthUrl, logPath) {
  return {
    name, entry, cwd, healthUrl, logPath,
    log: createWriteStream(logPath, { flags: "a" }),
    child: null, external: false, restartCount: 0, restartTimer: null,
    startedAt: 0, healthFailures: 0
  };
}

const services = [
  makeService("Song Request", path.join(root, "backend/song-request/src/server.js"),
    path.join(root, "backend/song-request"), `http://127.0.0.1:${nodePort}/health`, nodeLog),
  makeService("TikTok LIVE listener", path.join(root, "backend/tiktok-live-listener-node/src/server.js"),
    root, `http://127.0.0.1:${listenerPort}/health`, listenerLog)
];

let shuttingDown = false;
function write(service, level, message) {
  const line = `[${new Date().toISOString()}] [${level}] ${message}\n`;
  process.stdout.write(line);
  service.log.write(line);
}

function scheduleRestart(service) {
  if (shuttingDown || service.restartTimer) return;
  service.restartCount += 1;
  const delay = restartDelay(service.restartCount);
  write(service, "WARN", `${service.name} will restart in ${Math.round(delay / 1000)}s (attempt ${service.restartCount}).`);
  service.restartTimer = setTimeout(() => {
    service.restartTimer = null;
    start(service);
  }, delay);
}

function start(service) {
  if (shuttingDown || service.child) return;
  service.startedAt = Date.now();
  service.healthFailures = 0;
  write(service, "INFO", `Starting ${service.entry}`);
  const child = spawn(process.execPath, [service.entry], {
    cwd: service.cwd,
    env: process.env,
    stdio: ["ignore", "pipe", "pipe"]
  });
  service.child = child;
  child.stdout.on("data", chunk => service.log.write(chunk));
  child.stderr.on("data", chunk => service.log.write(chunk));
  child.on("error", error => write(service, "ERROR", `Spawn failed: ${error.message}`));
  child.on("close", (code, signal) => {
    if (service.child === child) service.child = null;
    write(service, "WARN", `${service.name} exited (code=${code}, signal=${signal || "none"}).`);
    scheduleRestart(service);
  });
}

async function probeHealth(service) {
  const response = await fetch(service.healthUrl, { signal: AbortSignal.timeout(3_000) });
  const body = await response.json().catch(() => ({}));
  if (!response.ok || body.ok !== true) throw new Error(`HTTP ${response.status}`);
}

async function adoptOrStart(service) {
  try {
    await probeHealth(service);
    service.external = true;
    service.startedAt = Date.now();
    write(service, "INFO", `Adopted an already-running ${service.name} process; no duplicate will be started.`);
  } catch {
    start(service);
  }
}

async function checkHealth(service) {
  if (shuttingDown) return;
  if (service.external) {
    try {
      await probeHealth(service);
      service.healthFailures = 0;
    } catch (error) {
      service.healthFailures += 1;
      write(service, "WARN", `Existing ${service.name} health check failed (${service.healthFailures}/3): ${error.message}`);
      if (service.healthFailures >= 3) {
        service.external = false;
        service.healthFailures = 0;
        write(service, "WARN", `Existing ${service.name} process is gone or unhealthy; taking over with a supervised process.`);
        start(service);
      }
    }
    return;
  }
  if (!service.child || Date.now() - service.startedAt < 20_000) return;
  try {
    await probeHealth(service);
    service.healthFailures = 0;
    if (service.restartCount > 0) {
      write(service, "INFO", `${service.name} health check recovered.`);
      service.restartCount = 0;
    }
  } catch (error) {
    service.healthFailures += 1;
    write(service, "WARN", `${service.name} health check failed (${service.healthFailures}/3): ${error.message}`);
    if (service.healthFailures >= 3 && service.child) {
      service.healthFailures = 0;
      const child = service.child;
      write(service, "ERROR", `${service.name} is unhealthy; restarting only this service.`);
      child.kill("SIGTERM");
      const forceKill = setTimeout(() => {
        if (service.child === child) child.kill("SIGKILL");
      }, 8_000);
      forceKill.unref();
    }
  }
}

const healthTimer = setInterval(() => {
  for (const service of services) void checkHealth(service);
}, 10_000);
healthTimer.unref();

for (const service of services) void adoptOrStart(service);
process.stdout.write("GEOZEN supervisor active: Song Request and TikTok LIVE listener are independently supervised.\n");

async function shutdown(exitCode = 0) {
  if (shuttingDown) return;
  shuttingDown = true;
  clearInterval(healthTimer);
  for (const service of services) {
    if (service.restartTimer) clearTimeout(service.restartTimer);
    service.restartTimer = null;
    if (service.child) service.child.kill("SIGTERM");
  }
  await Promise.all(services.map(service => new Promise(resolve => {
    const child = service.child;
    if (!child) return resolve();
    const timeout = setTimeout(() => {
      if (service.child === child) child.kill("SIGKILL");
      resolve();
    }, 8_000);
    child.once("close", () => {
      clearTimeout(timeout);
      resolve();
    });
  })));
  for (const service of services) service.log.end();
  process.exit(exitCode);
}

process.once("SIGINT", () => void shutdown(130));
process.once("SIGTERM", () => void shutdown(0));
process.once("uncaughtException", error => {
  process.stderr.write("GEOZEN supervisor uncaught exception: " + (error?.stack || error) + "\n");
  void shutdown(1);
});
process.once("unhandledRejection", error => {
  process.stderr.write("GEOZEN supervisor unhandled rejection: " + (error?.stack || error) + "\n");
  void shutdown(1);
});
