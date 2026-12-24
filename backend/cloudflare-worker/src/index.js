const JSON_HEADERS = { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" };

class TikTokSessionExpiredError extends Error {}

function json(data, status = 200) {
  return new Response(JSON.stringify(data), { status, headers: JSON_HEADERS });
}
function b64(bytes) {
  let s = "";
  for (const b of new Uint8Array(bytes)) s += String.fromCharCode(b);
  return btoa(s);
}
function fromB64(value) {
  return Uint8Array.from(atob(value), c => c.charCodeAt(0));
}
async function sha256(value) {
  return b64(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value)));
}
async function encrypt(value, secret) {
  const raw = fromB64(secret);
  if (raw.length !== 32) throw new Error("TOKEN_ENCRYPTION_KEY must be base64 for exactly 32 random bytes");
  const key = await crypto.subtle.importKey("raw", raw, "AES-GCM", false, ["encrypt"]);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ciphertext = await crypto.subtle.encrypt({ name: "AES-GCM", iv }, key, new TextEncoder().encode(JSON.stringify(value)));
  return JSON.stringify({ iv: b64(iv), data: b64(ciphertext) });
}
async function decrypt(value, secret) {
  const envelope = JSON.parse(value);
  const key = await crypto.subtle.importKey("raw", fromB64(secret), "AES-GCM", false, ["decrypt"]);
  const plain = await crypto.subtle.decrypt({ name: "AES-GCM", iv: fromB64(envelope.iv) }, key, fromB64(envelope.data));
  return JSON.parse(new TextDecoder().decode(plain));
}
function randomToken() {
  return b64(crypto.getRandomValues(new Uint8Array(32))).replaceAll("+", "-").replaceAll("/", "_").replaceAll("=", "");
}
async function readBody(request) {
  const raw = await request.text();
  if (raw.length > 12000) throw new Error("Request body too large");
  return JSON.parse(raw);
}
async function exchangeCode(env, code, codeVerifier, redirectUri = env.TIKTOK_REDIRECT_URI) {
  const form = new URLSearchParams({
    client_key: env.TIKTOK_CLIENT_KEY,
    client_secret: env.TIKTOK_CLIENT_SECRET,
    code,
    grant_type: "authorization_code",
    redirect_uri: redirectUri
  });
  if (codeVerifier) form.set("code_verifier", codeVerifier);
  const response = await fetch("https://open.tiktokapis.com/v2/oauth/token/", {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded", "cache-control": "no-cache" },
    body: form
  });
  const data = await response.json();
  if (!response.ok || data.error || !data.access_token || !data.open_id) {
    return { error: data.error || "token_exchange_failed", detail: data.error_description || "TikTok token exchange failed" };
  }
  return { token: data };
}
async function exchangeEulerCode(env, code, redirectUri) {
  const response = await fetch("https://tiktok.eulerstream.com/tiktok/oauth/token", {
    method: "POST",
    headers: { "content-type": "application/json", "cache-control": "no-cache" },
    body: JSON.stringify({
      grant_type: "authorization_code",
      code,
      redirect_uri: redirectUri,
      client_id: env.EULER_OAUTH_CLIENT_ID,
      client_secret: env.EULER_OAUTH_CLIENT_SECRET
    })
  });
  const result = await response.json();
  if (!response.ok || Number(result.code) !== 200 || !result.data?.access_token || !result.data?.refresh_token) {
    throw new Error("euler_token_exchange_failed");
  }
  return result.data;
}
async function ensureEulerOAuthTables(env) {
  await env.DB.prepare(`CREATE TABLE IF NOT EXISTS euler_oauth_states (
    state_hash TEXT PRIMARY KEY,
    session_hash TEXT NOT NULL,
    expires_at INTEGER NOT NULL
  )`).run();
  await env.DB.prepare(`CREATE TABLE IF NOT EXISTS euler_oauth_tokens (
    session_hash TEXT PRIMARY KEY,
    encrypted_tokens TEXT NOT NULL,
    access_expires_at INTEGER NOT NULL,
    refresh_expires_at INTEGER NOT NULL,
    scopes_json TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL
  )`).run();
}
function hasScope(tokens, scope) {
  return String(tokens.scope || "").split(/[,\s]+/).includes(scope);
}
async function getProfile(accessToken, includeProfile = false) {
  const fields = ["open_id", "display_name", "avatar_url"];
  if (includeProfile) fields.push("username", "profile_web_link", "profile_deep_link");
  const endpoint = new URL("https://open.tiktokapis.com/v2/user/info/");
  endpoint.searchParams.set("fields", fields.join(","));
  const response = await fetch(endpoint, {
    headers: { authorization: `Bearer ${accessToken}` }
  });
  const data = await response.json();
  if (response.status === 401 || response.status === 403) {
    throw new TikTokSessionExpiredError("TikTok authorization expired; reconnect account");
  }
  if (!response.ok || data.error?.code && data.error.code !== "ok") throw new Error("TikTok profile request failed");
  return data.data?.user || {};
}
function getTikTokUsername(profile) {
  // TikTok User Info v2 exposes `username` under user.info.profile.
  // Prefer the canonical field; profile links remain a compatibility fallback.
  const directUsername = String(profile.username || "").trim().replace(/^@/, "");
  if (/^[A-Za-z0-9._]{2,24}$/.test(directUsername)) return directUsername;
  for (const candidate of [profile.profile_web_link, profile.profile_deep_link]) {
    try {
      const link = new URL(String(candidate || ""));
      if (link.protocol !== "https:" || !["tiktok.com", "www.tiktok.com"].includes(link.hostname.toLowerCase())) continue;
      const match = link.pathname.match(/^\/@([A-Za-z0-9._]{2,24})\/?$/);
      if (match) return match[1];
    } catch { }
  }
  return "";
}
async function refreshIfNeeded(env, row, tokenData) {
  if (Number(row.access_expires_at) - Date.now() > 5 * 60 * 1000) return { tokens: tokenData, refreshed: false };
  const form = new URLSearchParams({
    client_key: env.TIKTOK_CLIENT_KEY,
    client_secret: env.TIKTOK_CLIENT_SECRET,
    grant_type: "refresh_token",
    refresh_token: tokenData.refresh_token
  });
  const response = await fetch("https://open.tiktokapis.com/v2/oauth/token/", {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: form
  });
  const next = await response.json();
  if (!response.ok || next.error || !next.access_token) {
    if (response.status === 401 || response.status === 403 || next.error === "invalid_grant") {
      throw new TikTokSessionExpiredError("TikTok authorization expired; reconnect account");
    }
    throw new Error("TikTok token refresh failed");
  }
  return { tokens: { ...tokenData, ...next, scope: next.scope || tokenData.scope }, refreshed: true };
}
async function requireSession(request, env) {
  const header = request.headers.get("authorization") || "";
  const token = header.startsWith("Bearer ") ? header.slice(7) : "";
  if (token.length < 32) return null;
  const hash = await sha256(token);
  const row = await env.DB.prepare("SELECT session_hash, encrypted_tokens, access_expires_at, refresh_expires_at FROM tiktok_sessions WHERE session_hash = ? AND refresh_expires_at > ?").bind(hash, Date.now()).first();
  if (!row) return null;
  const decrypted = await decrypt(row.encrypted_tokens, env.TOKEN_ENCRYPTION_KEY);
  const { tokens, refreshed } = await refreshIfNeeded(env, row, decrypted);
  if (refreshed) {
    const now = Date.now();
    await env.DB.prepare("UPDATE tiktok_sessions SET encrypted_tokens = ?, access_expires_at = ?, refresh_expires_at = ?, updated_at = ? WHERE session_hash = ?")
      .bind(await encrypt(tokens, env.TOKEN_ENCRYPTION_KEY), now + Number(tokens.expires_in) * 1000, now + Number(tokens.refresh_expires_in) * 1000, now, hash).run();
  }
  return { hash, tokens };
}


async function signState(state, secret) {
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return b64(await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(state))).replaceAll("+", "-").replaceAll("/", "_").replaceAll("=", "");
}
async function verifyState(state, signature, secret) {
  const expected = await signState(state, secret);
  if (expected.length !== signature.length) return false;
  let diff = 0;
  for (let i = 0; i < expected.length; i++) diff |= expected.charCodeAt(i) ^ signature.charCodeAt(i);
  return diff === 0;
}
function htmlResult(title, message) {
  return new Response(`<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>${title} — GEOZEN</title><body style="font:16px system-ui;max-width:520px;margin:15vh auto;padding:24px;color:#211d1b"><h2>${title}</h2><p>${message}</p></body></html>`, { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" } });
}

const LEGAL_EMAIL = "rexlapis04@gmail.com";
const webRedirectUri = env => env.TIKTOK_WEB_REDIRECT_URI || env.TIKTOK_REDIRECT_URI || "";
function legalPage(title, body) {
  return new Response(`<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>${title} — GEOZEN</title>
<style>body{font:16px/1.65 system-ui,-apple-system,Segoe UI,sans-serif;max-width:820px;margin:40px auto;padding:0 20px;color:#202124}h1,h2{line-height:1.25}a{color:#1769e0}small{color:#666}</style></head>
<body><header><h1>${title}</h1><p><strong>GEOZEN</strong> · Last updated: December 18, 2026</p></header>${body}
<footer><hr><p>Contact: <a href="mailto:${LEGAL_EMAIL}">${LEGAL_EMAIL}</a></p></footer></body></html>`, {headers:{"content-type":"text/html; charset=utf-8","cache-control":"public, max-age=3600"}});
}
const TERMS_PAGE = `
<h2>1. About GEOZEN</h2><p>GEOZEN is an application for configuring and managing live-streaming workflows. Features may change as the application is developed.</p>
<h2>2. Account connection</h2><p>You may connect a TikTok account using TikTok Login Kit. You must use an account you own or are authorized to use, and you are responsible for activity on that account. GEOZEN does not ask for or store your TikTok password.</p>
<h2>3. Acceptable use</h2><p>Do not use GEOZEN to violate laws, platform rules, intellectual-property rights, or another person's rights; interfere with the service; or attempt unauthorized access.</p>
<h2>4. Third-party services</h2><p>TikTok and other third-party services are operated independently and are subject to their own terms and policies. GEOZEN is not affiliated with, endorsed by, or sponsored by TikTok. Connecting a TikTok account does not guarantee access to TikTok LIVE or any publishing feature.</p>
<h2>5. Availability and changes</h2><p>GEOZEN is provided as available. Features may be modified, suspended, or discontinued. We do not guarantee uninterrupted or error-free operation.</p>
<h2>6. Limitation</h2><p>To the extent permitted by applicable law, GEOZEN is not liable for indirect or consequential loss arising from use of the application or third-party services.</p>
<h2>7. Termination and contact</h2><p>You may disconnect your account through the application where that feature is available, or contact us to request assistance with account-session deletion. Questions about these terms can be sent to the contact email below.</p>
`;
const PRIVACY_PAGE = `
<h2>1. Information we process</h2><p>When you choose to connect TikTok, GEOZEN may receive the authorization information returned by TikTok and profile fields permitted by your granted scopes, such as TikTok open ID, display name, profile image URL, and a profile link used to identify your LIVE username. GEOZEN also creates an application session token.</p>
<h2>2. How information is used</h2><p>We use this information to sign you in, display your connected basic profile, maintain your GEOZEN session, refresh authorization when supported, and provide account connection and logout functions.</p>
<h2>3. Token security and storage</h2><p>TikTok access and refresh tokens are sent to the GEOZEN backend and encrypted before storage. The backend stores a hash of the GEOZEN session token rather than the session token itself. The TikTok client secret is kept on the backend and is not embedded in the Android application.</p>
<h2>4. Service providers and sharing</h2><p>GEOZEN uses Cloudflare infrastructure to operate its backend and database. Information is processed by that infrastructure to provide the service. We do not sell personal information. We do not share it with other parties except as needed to operate the service, comply with law, or protect the service and its users.</p>
<h2>5. Retention and deletion</h2><p>Session records are retained while needed to provide the connected-account session and are removed when you log out or when the session expires, subject to operational backup and security requirements. You can contact us to request deletion assistance.</p>
<h2>6. Your choices</h2><p>You choose whether to connect TikTok and grant the requested permissions. You can stop using GEOZEN and revoke permissions through TikTok's account settings. You may also contact us with privacy questions or deletion requests.</p>
<h2>7. Children and changes</h2><p>GEOZEN is not intended for children under 13. We may update this policy as the application changes. The latest version will be published at this URL.</p>
`;

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    // TikTok Webhooks: verify the raw request body before accepting an event.
    if (request.method === "POST" && url.pathname === "/webhooks/tiktok") {
      if (!env.TIKTOK_CLIENT_SECRET || !env.DB) {
        return json({ error: "webhook_not_configured" }, 503);
      }
      const rawBody = await request.text();
      if (rawBody.length > 256000) return json({ error: "payload_too_large" }, 413);

      const signatureHeader = request.headers.get("TikTok-Signature") || "";
      const parts = Object.fromEntries(signatureHeader.split(",").map(part => {
        const index = part.indexOf("=");
        return index > 0 ? [part.slice(0, index).trim(), part.slice(index + 1).trim()] : ["", ""];
      }).filter(([key]) => key));
      const timestamp = parts.t || "";
      const receivedSignature = (parts.s || "").toLowerCase();

      if (!/^\d+$/.test(timestamp) || !/^[a-f0-9]{64}$/.test(receivedSignature)) {
        return json({ error: "invalid_webhook_signature" }, 401);
      }
      const timestampSeconds = Number(timestamp);
      if (!Number.isSafeInteger(timestampSeconds) || Math.abs(Date.now() / 1000 - timestampSeconds) > 300) {
        return json({ error: "webhook_timestamp_expired" }, 401);
      }

      const key = await crypto.subtle.importKey(
        "raw",
        new TextEncoder().encode(env.TIKTOK_CLIENT_SECRET),
        { name: "HMAC", hash: "SHA-256" },
        false,
        ["sign"]
      );
      const signedPayload = new TextEncoder().encode(timestamp + "." + rawBody);
      const digest = new Uint8Array(await crypto.subtle.sign("HMAC", key, signedPayload));
      const expectedSignature = Array.from(digest, byte => byte.toString(16).padStart(2, "0")).join("");
      let mismatch = expectedSignature.length ^ receivedSignature.length;
      for (let i = 0; i < Math.min(expectedSignature.length, receivedSignature.length); i++) {
        mismatch |= expectedSignature.charCodeAt(i) ^ receivedSignature.charCodeAt(i);
      }
      if (mismatch !== 0) return json({ error: "invalid_webhook_signature" }, 401);

      let payload;
      try {
        payload = JSON.parse(rawBody);
      } catch {
        return json({ error: "invalid_json" }, 400);
      }

      const logId = request.headers.get("x-tt-logid") || "";
      const eventType = String(payload.event || payload.event_type || payload.type || "unknown").slice(0, 120);
      const receivedAt = Date.now();
      await env.DB.prepare(`
        CREATE TABLE IF NOT EXISTS tiktok_webhook_events (
          log_id TEXT PRIMARY KEY,
          event_type TEXT NOT NULL,
          payload_json TEXT NOT NULL,
          received_at INTEGER NOT NULL
        )
      `).run();

      // TikTok may retry deliveries; x-tt-logid makes receipt idempotent.
      const id = logId || await sha256(timestamp + "." + rawBody);
      await env.DB.prepare(
        "INSERT OR IGNORE INTO tiktok_webhook_events (log_id, event_type, payload_json, received_at) VALUES (?, ?, ?, ?)"
      ).bind(id, eventType, rawBody, receivedAt).run();

      return json({ ok: true, received: true });
    }
    if (request.method === "GET" && url.pathname === "/privacy/tiktokq3NaGbP6YcYPjOdAn6UrOEz2otpUBjqE.txt") {
      return new Response("tiktok-developers-site-verification=q3NaGbP6YcYPjOdAn6UrOEz2otpUBjqE", {
        status: 200,
        headers: { "content-type": "text/plain; charset=utf-8", "cache-control": "public, max-age=300" }
      });
    }
    if (request.method === "GET" && url.pathname === "/tiktokYJNRdrEN89Uahu5NvvcV817mKxZIc4b1.txt") {
      return new Response("tiktok-developers-site-verification=YJNRdrEN89Uahu5NvvcV817mKxZIc4b1", {
        status: 200,
        headers: { "content-type": "text/plain; charset=utf-8", "cache-control": "public, max-age=300" }
      });
    }
    if (request.method === "GET" && url.pathname === "/tiktokFJ5UdD52o2sFXo73FvIkSXHjsA8VnvIA.txt") {
      return new Response("tiktok-developers-site-verification=FJ5UdD52o2sFXo73FvIkSXHjsA8VnvIA", {
        status: 200,
        headers: { "content-type": "text/plain; charset=utf-8", "cache-control": "public, max-age=300" }
      });
    }
    if (request.method === "GET" && url.pathname === "/terms/tiktokPG9fCuplNjEXh05mtvM9kUxZ7HQFUGVU.txt") {
      return new Response("tiktok-developers-site-verification=PG9fCuplNjEXh05mtvM9kUxZ7HQFUGVU", {
        status: 200,
        headers: { "content-type": "text/plain; charset=utf-8", "cache-control": "public, max-age=300" }
      });
    }
    if (request.method === "GET" && url.pathname === "/terms") return legalPage("Terms of Service", TERMS_PAGE);
    if (request.method === "GET" && url.pathname === "/privacy") return legalPage("Privacy Policy", PRIVACY_PAGE);
    if (request.method === "GET" && url.pathname === "/.well-known/assetlinks.json") {
      const fingerprints = String(env.ANDROID_SHA256_CERT_FINGERPRINTS || "").split(",").map(x => x.trim()).filter(Boolean);
      if (!env.ANDROID_PACKAGE_NAME || fingerprints.length === 0) return json({ error: "asset_links_not_configured" }, 503);
      return json([{
        relation: ["delegate_permission/common.handle_all_urls"],
        target: { namespace: "android_app", package_name: env.ANDROID_PACKAGE_NAME, sha256_cert_fingerprints: fingerprints }
      }]);
    }
    if (request.method === "POST" && url.pathname === "/v1/euler/oauth/start") {
      try {
        if (!env.DB || !env.TOKEN_ENCRYPTION_KEY || !env.EULER_OAUTH_CLIENT_ID || !env.EULER_OAUTH_CLIENT_SECRET) {
          return json({ error: "euler_oauth_not_configured" }, 503);
        }
        const session = await requireSession(request, env);
        if (!session?.tokens?.open_id) return json({ error: "session_invalid" }, 401);
        const redirectUri = String(env.EULER_OAUTH_REDIRECT_URI || new URL("/oauth/euler/callback", url.origin).toString()).trim();
        if (!redirectUri.startsWith("https://")) return json({ error: "euler_redirect_uri_must_be_https" }, 503);
        await ensureEulerOAuthTables(env);
        const state = randomToken();
        const now = Date.now();
        await env.DB.prepare("INSERT INTO euler_oauth_states (state_hash, session_hash, expires_at) VALUES (?, ?, ?)")
          .bind(await sha256(state), session.hash, now + 10 * 60 * 1000).run();
        const authorize = new URL("https://www.eulerstream.com/tiktok/oauth/authorize");
        authorize.search = new URLSearchParams({
          client_id: env.EULER_OAUTH_CLIENT_ID,
          redirect_uri: redirectUri,
          response_type: "code",
          scope: "webcast:chat",
          state
        }).toString();
        return json({ authorizationUrl: authorize.toString(), redirectUri, expiresIn: 600 });
      } catch (error) {
        return json({ error: "euler_oauth_start_failed", detail: error instanceof Error ? error.message : "Unexpected error" }, 500);
      }
    }
    if (request.method === "GET" && url.pathname === "/oauth/euler/callback") {
      const state = String(url.searchParams.get("state") || "");
      const code = String(url.searchParams.get("code") || "");
      const error = String(url.searchParams.get("error_description") || url.searchParams.get("error") || "");
      const redirectUri = String(env.EULER_OAUTH_REDIRECT_URI || new URL("/oauth/euler/callback", url.origin).toString()).trim();
      if (error) return htmlResult("Euler authorization cancelled", "Authorization was not completed. Return to GEOZEN and try again.");
      if (!state || state.length > 256 || !code || code.length > 4096) {
        return new Response(htmlResult("Euler authorization failed", "The authorization response is invalid or expired. Return to GEOZEN and try again.").body, { status: 400, headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" } });
      }
      try {
        if (!env.DB || !env.TOKEN_ENCRYPTION_KEY || !env.EULER_OAUTH_CLIENT_ID || !env.EULER_OAUTH_CLIENT_SECRET) {
          return htmlResult("GEOZEN Euler OAuth is not configured", "Backend configuration is incomplete. Return to GEOZEN.");
        }
        await ensureEulerOAuthTables(env);
        const stateHash = await sha256(state);
        const stateRow = await env.DB.prepare("SELECT session_hash, expires_at FROM euler_oauth_states WHERE state_hash = ?").bind(stateHash).first();
        await env.DB.prepare("DELETE FROM euler_oauth_states WHERE state_hash = ?").bind(stateHash).run();
        if (!stateRow || Number(stateRow.expires_at) < Date.now()) {
          return new Response(htmlResult("Euler authorization expired", "The authorization request expired or was already used. Return to GEOZEN and start again.").body, { status: 400, headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" } });
        }
        const tokens = await exchangeEulerCode(env, code, redirectUri);
        const scopes = Array.isArray(tokens.scopes) ? tokens.scopes.map(String) : String(tokens.scopes || "").split(/[\s,]+/).filter(Boolean);
        if (!scopes.includes("webcast:chat")) {
          return new Response(htmlResult("Chat permission missing", "Euler did not grant webcast:chat. Return to GEOZEN and authorize again with the chat permission.").body, { status: 403, headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" } });
        }
        const now = Date.now();
        await env.DB.prepare(`INSERT INTO euler_oauth_tokens (session_hash, encrypted_tokens, access_expires_at, refresh_expires_at, scopes_json, created_at, updated_at)
          VALUES (?, ?, ?, ?, ?, ?, ?)
          ON CONFLICT(session_hash) DO UPDATE SET encrypted_tokens=excluded.encrypted_tokens, access_expires_at=excluded.access_expires_at, refresh_expires_at=excluded.refresh_expires_at, scopes_json=excluded.scopes_json, updated_at=excluded.updated_at`)
          .bind(stateRow.session_hash, await encrypt(tokens, env.TOKEN_ENCRYPTION_KEY), now + Number(tokens.expires_in) * 1000, now + Number(tokens.refresh_expires_in) * 1000, JSON.stringify(scopes), now, now).run();
        return htmlResult("Euler connected to GEOZEN", "The chat permission was saved securely. Return to GEOZEN to continue.");
      } catch {
        return new Response(htmlResult("Euler authorization failed", "GEOZEN could not complete the secure token exchange. Return to GEOZEN and try again.").body, { status: 502, headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" } });
      }
    }
    if (request.method === "GET" && url.pathname === "/v1/euler/oauth/status") {
      try {
        if (!env.DB || !env.TOKEN_ENCRYPTION_KEY) return json({ error: "server_not_configured" }, 503);
        const session = await requireSession(request, env);
        if (!session) return json({ error: "session_invalid" }, 401);
        await ensureEulerOAuthTables(env);
        const row = await env.DB.prepare("SELECT access_expires_at, refresh_expires_at, scopes_json FROM euler_oauth_tokens WHERE session_hash = ?").bind(session.hash).first();
        if (!row) return json({ connected: false, requiredScope: "webcast:chat" });
        return json({
          connected: true,
          hasChatScope: JSON.parse(row.scopes_json || "[]").includes("webcast:chat"),
          accessExpiresAt: Number(row.access_expires_at),
          refreshExpiresAt: Number(row.refresh_expires_at),
          scopes: JSON.parse(row.scopes_json || "[]")
        });
      } catch {
        return json({ error: "euler_oauth_status_failed" }, 500);
      }
    }
    if (request.method === "GET" && url.pathname === "/oauth/tiktok/start") {
      if (!env.TIKTOK_CLIENT_KEY || !env.TIKTOK_CLIENT_SECRET || !webRedirectUri(env)) return htmlResult("GEOZEN Login belum siap", "Konfigurasi Login Kit Web di backend belum lengkap.");
      const state = randomToken();
      const signature = await signState(state, env.TIKTOK_CLIENT_SECRET);
      const authorize = new URL("https://www.tiktok.com/v2/auth/authorize/");
      authorize.search = new URLSearchParams({
        client_key: env.TIKTOK_CLIENT_KEY,
        response_type: "code",
        scope: "user.info.basic,user.info.profile",
        redirect_uri: webRedirectUri(env),
        state
      }).toString();
      return new Response(null, { status: 302, headers: {
        location: authorize.toString(),
        "set-cookie": `geozen_oauth_state=${state}.${signature}; HttpOnly; Secure; SameSite=Lax; Path=/oauth/tiktok; Max-Age=600`,
        "cache-control": "no-store"
      }});
    }
    if (request.method === "GET" && url.pathname === "/oauth/tiktok/callback") {
      const state = url.searchParams.get("state") || "";
      const code = url.searchParams.get("code") || "";
      const error = url.searchParams.get("error_description") || url.searchParams.get("error") || "";
      const cookie = (request.headers.get("cookie") || "").split(";").map(v => v.trim()).find(v => v.startsWith("geozen_oauth_state="))?.slice("geozen_oauth_state=".length) || "";
      const [cookieState, signature] = cookie.split(".");
      const clearCookie = "geozen_oauth_state=; HttpOnly; Secure; SameSite=Lax; Path=/oauth/tiktok; Max-Age=0";
      if (error) return new Response(htmlResult("Login TikTok gagal", "TikTok tidak menyelesaikan otorisasi. Silakan kembali ke GEOZEN dan coba lagi.").body, { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store", "set-cookie": clearCookie }});
      if (!state || !code || !cookieState || cookieState !== state || !signature || !env.TIKTOK_CLIENT_SECRET || !await verifyState(state, signature, env.TIKTOK_CLIENT_SECRET)) {
        return new Response(htmlResult("Permintaan login tidak valid", "Verifikasi keamanan gagal atau sesi login kedaluwarsa. Silakan mulai login lagi dari GEOZEN.").body, { status: 400, headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store", "set-cookie": clearCookie }});
      }
      if (!env.TIKTOK_CLIENT_KEY || !webRedirectUri(env) || !env.TOKEN_ENCRYPTION_KEY || !env.DB) return htmlResult("GEOZEN Login belum siap", "Konfigurasi backend belum lengkap.");
      try {
        const result = await exchangeCode(env, code, null, webRedirectUri(env));
        if (result.error) return new Response(htmlResult("Login TikTok gagal", "TikTok tidak menerima pertukaran kode autentikasi. Silakan coba lagi.").body, { status: 401, headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store", "set-cookie": clearCookie }});
        const tokens = result.token;
        const profile = await getProfile(tokens.access_token, hasScope(tokens, "user.info.profile"));
        const now = Date.now();
        const sessionToken = randomToken();
        const sessionHash = await sha256(sessionToken);
        await env.DB.prepare("INSERT INTO tiktok_sessions (session_hash, encrypted_tokens, access_expires_at, refresh_expires_at, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?)")
          .bind(sessionHash, await encrypt(tokens, env.TOKEN_ENCRYPTION_KEY), now + Number(tokens.expires_in) * 1000, now + Number(tokens.refresh_expires_in) * 1000, now, now).run();
        await env.DB.prepare("CREATE TABLE IF NOT EXISTS tiktok_oauth_tickets (ticket_hash TEXT PRIMARY KEY, encrypted_payload TEXT NOT NULL, expires_at INTEGER NOT NULL)").run();
        const ticket = randomToken();
        await env.DB.prepare("INSERT INTO tiktok_oauth_tickets (ticket_hash, encrypted_payload, expires_at) VALUES (?, ?, ?)")
          .bind(await sha256(ticket), await encrypt({ sessionToken, profile: { openId: profile.open_id || tokens.open_id, displayName: profile.display_name || "", avatarUrl: profile.avatar_url || "", username: getTikTokUsername(profile) } }, env.TOKEN_ENCRYPTION_KEY), now + 2 * 60 * 1000).run();
        const deepLink = `geozen://oauth/tiktok/callback?ticket=${ticket}`;
        const page = `<!doctype html><html lang="id"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>TikTok terhubung — GEOZEN</title><body style="font:16px system-ui;max-width:520px;margin:15vh auto;padding:24px;color:#211d1b"><h2>TikTok berhasil terhubung</h2><p>Akun TikTok berhasil diotorisasi. Kembali ke GEOZEN untuk menyelesaikan proses.</p><p><a href="${deepLink}">Kembali ke GEOZEN</a></p><script>location.replace("${deepLink}")</script></body></html>`;
        return new Response(page, { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store", "set-cookie": clearCookie }});
      } catch {
        return new Response(htmlResult("Login TikTok gagal", "Terjadi kesalahan saat menghubungkan akun. Silakan coba lagi.").body, { status: 500, headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store", "set-cookie": clearCookie }});
      }
    }
    // Android sends listener lifecycle and song-settings requests to the public Cloudflare URL.
    // Forward only these fixed paths to the explicitly configured Altare Node service.
    const isLiveControlRoute =
      (request.method === "POST" && ["/api/live/connect", "/api/live/heartbeat", "/api/live/disconnect", "/api/live/send-chat"].includes(url.pathname)) ||
      (request.method === "GET" && url.pathname === "/api/live/diagnostics");
    const isSongSettingsRoute = ["GET", "PUT"].includes(request.method) && url.pathname === "/api/song-settings";
    if (isLiveControlRoute || isSongSettingsRoute) {
      const nodeBase = String(env.NODE_CONTROL_URL || "").trim().replace(/\/+$/, "");
      if (!nodeBase) return json({ error: "node_control_not_configured" }, 503);
      let nodeUrl;
      try {
        nodeUrl = new URL(nodeBase);
        if (!["http:", "https:"].includes(nodeUrl.protocol) || nodeUrl.username || nodeUrl.password) {
          throw new Error("invalid_protocol");
        }
      } catch {
        return json({ error: "node_control_invalid_url" }, 503);
      }
      const upstreamHeaders = {
        authorization: request.headers.get("authorization") || "",
        accept: "application/json"
      };
      const init = { method: request.method, headers: upstreamHeaders, redirect: "manual" };
      if (request.method !== "GET" && request.method !== "HEAD") {
        upstreamHeaders["content-type"] = request.headers.get("content-type") || "application/json";
        init.body = await request.arrayBuffer();
      }
      let upstream;
      try {
        upstream = await fetch(nodeBase + url.pathname, init);
      } catch {
        return json({ error: "node_control_unreachable" }, 502);
      }
      const headers = new Headers();
      headers.set("content-type", upstream.headers.get("content-type") || "application/json; charset=utf-8");
      headers.set("cache-control", "no-store");
      return new Response(upstream.body, { status: upstream.status, headers });
    }

    if (request.method === "POST" && url.pathname === "/v1/internal/live/event") {
      if (!env.LIVE_ROOMS || !env.RELAY_INGEST_SECRET) return json({ error: "relay_ingest_not_configured" }, 503);
      const supplied = request.headers.get("authorization") || "";
      const token = supplied.startsWith("Bearer ") ? supplied.slice(7) : "";
      const expected = String(env.RELAY_INGEST_SECRET);
      let mismatch = token.length ^ expected.length;
      for (let i = 0; i < Math.min(token.length, expected.length); i++) mismatch |= token.charCodeAt(i) ^ expected.charCodeAt(i);
      if (!token || mismatch !== 0) return json({ error: "unauthorized" }, 401);
      let body; try { body = await readBody(request); } catch { return json({ error: "invalid_body" }, 400); }
      const openId = String(body.openId || ""); const event = String(body.event || "");
      const relayId = String(body.relayId || "");
      if (!/^[A-Za-z0-9_-]{4,128}$/.test(openId) ||
          !["live_event", "live_stats", "queue_update", "song_request_accepted", "song_request_rejected", "song_command_result", "song_control", "song_settings"].includes(event) ||
          (relayId && !/^[A-Za-z0-9_-]{8,128}$/.test(relayId))) return json({ error: "invalid_relay_packet" }, 400);
      const id = env.LIVE_ROOMS.idFromName(openId);
      const result = await env.LIVE_ROOMS.get(id).fetch("https://geozen.internal/ingest", {
        method: "POST", headers: { "content-type": "application/json" },
        body: JSON.stringify({ openId, event, data: body.data ?? {}, relayId })
      });
      if (!result.ok) return json({ error: "relay_ingest_failed" }, 502);
      return json({ ok: true });
    }
    if (url.pathname === "/v1/live/ws") {
      if (request.method !== "GET" || request.headers.get("Upgrade")?.toLowerCase() !== "websocket") {
        return json({ error: "websocket_upgrade_required" }, 426);
      }
      if (!env.LIVE_ROOMS || !env.DB || !env.TOKEN_ENCRYPTION_KEY) return json({ error: "live_relay_not_configured" }, 503);
      let session;
      try {
        session = await requireSession(request, env);
      } catch (error) {
        return json({
          error: error instanceof TikTokSessionExpiredError ? "session_invalid" : "session_validation_failed"
        }, error instanceof TikTokSessionExpiredError ? 401 : 502);
      }
      if (!session?.tokens?.open_id) return json({ error: "session_invalid" }, 401);
      const openId = String(session.tokens.open_id);
      const id = env.LIVE_ROOMS.idFromName(openId);
      const headers = new Headers(request.headers);
      headers.set("x-geozen-open-id", openId);
      return env.LIVE_ROOMS.get(id).fetch(new Request(request, { headers }));
    }
    if (request.method === "GET" && url.pathname === "/health") return json({
      ok: true, service: "geozen-cloudflare",
      oauthConfigured: Boolean(env.TIKTOK_CLIENT_KEY && env.TIKTOK_CLIENT_SECRET && (env.TIKTOK_WEB_REDIRECT_URI || env.TIKTOK_REDIRECT_URI) && env.TOKEN_ENCRYPTION_KEY && env.DB),
      webRedirectConfigured: Boolean(env.TIKTOK_WEB_REDIRECT_URI || env.TIKTOK_REDIRECT_URI),
      assetLinksConfigured: Boolean(env.ANDROID_PACKAGE_NAME && String(env.ANDROID_SHA256_CERT_FINGERPRINTS || "").trim()),
      liveRelayConfigured: Boolean(env.LIVE_ROOMS && env.RELAY_INGEST_SECRET),
      nodeControlConfigured: Boolean(String(env.NODE_CONTROL_URL || "").trim()),
      eulerOauthConfigured: Boolean(env.EULER_OAUTH_CLIENT_ID && env.EULER_OAUTH_CLIENT_SECRET && env.TOKEN_ENCRYPTION_KEY && env.DB),
      eulerOauthRedirectConfigured: Boolean(env.EULER_OAUTH_REDIRECT_URI),
    });
    if (request.method === "POST" && url.pathname === "/v1/tiktok/oauth/exchange") {
      try {
        if (!env.TIKTOK_CLIENT_KEY || !env.TIKTOK_CLIENT_SECRET || !env.TIKTOK_REDIRECT_URI || !env.TOKEN_ENCRYPTION_KEY || !env.DB) return json({ error: "server_not_configured" }, 503);
        const body = await readBody(request);
        const code = String(body.code || "");
        const verifier = String(body.codeVerifier || "");
        if (code.length < 8 || code.length > 4096 || verifier.length < 43 || verifier.length > 128) return json({ error: "invalid_oauth_payload" }, 400);
        const result = await exchangeCode(env, code, verifier);
        if (result.error) return json({ error: result.error, detail: result.detail }, 401);
        const tokens = result.token;
        const profile = await getProfile(tokens.access_token, hasScope(tokens, "user.info.profile"));
        const sessionToken = randomToken();
        const sessionHash = await sha256(sessionToken);
        const now = Date.now();
        await env.DB.prepare("INSERT INTO tiktok_sessions (session_hash, encrypted_tokens, access_expires_at, refresh_expires_at, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?)")
          .bind(sessionHash, await encrypt(tokens, env.TOKEN_ENCRYPTION_KEY), now + Number(tokens.expires_in) * 1000, now + Number(tokens.refresh_expires_in) * 1000, now, now).run();
        return json({ sessionToken, profile: { openId: profile.open_id || tokens.open_id, displayName: profile.display_name || "", avatarUrl: profile.avatar_url || "", username: getTikTokUsername(profile) }, scopes: tokens.scope || "", expiresIn: tokens.expires_in });
      } catch (error) {
        return json({ error: "oauth_exchange_error", detail: error instanceof Error ? error.message : "Unexpected error" }, 500);
      }
    }
    if (request.method === "POST" && url.pathname === "/v1/tiktok/oauth/complete") {
      try {
        if (!env.DB || !env.TOKEN_ENCRYPTION_KEY) return json({ error: "server_not_configured" }, 503);
        const body = await readBody(request);
        const ticket = String(body.ticket || "");
        if (ticket.length < 32 || ticket.length > 128) return json({ error: "invalid_ticket" }, 400);
        const hash = await sha256(ticket);
        const row = await env.DB.prepare("SELECT encrypted_payload, expires_at FROM tiktok_oauth_tickets WHERE ticket_hash = ?").bind(hash).first();
        if (!row || Number(row.expires_at) < Date.now()) {
          if (row) await env.DB.prepare("DELETE FROM tiktok_oauth_tickets WHERE ticket_hash = ?").bind(hash).run();
          return json({ error: "ticket_expired_or_used" }, 401);
        }
        await env.DB.prepare("DELETE FROM tiktok_oauth_tickets WHERE ticket_hash = ?").bind(hash).run();
        return json(await decrypt(row.encrypted_payload, env.TOKEN_ENCRYPTION_KEY));
      } catch (error) {
        return json({ error: "oauth_complete_error", detail: error instanceof Error ? error.message : "Unexpected error" }, 500);
      }
    }
    if (request.method === "GET" && url.pathname === "/v1/tiktok/session") {
      try {
        const session = await requireSession(request, env);
        if (!session) return json({ error: "session_invalid" }, 401);
        const profile = await getProfile(session.tokens.access_token, hasScope(session.tokens, "user.info.profile"));
        return json({ connected: true, profile: { openId: profile.open_id || session.tokens.open_id, displayName: profile.display_name || "", avatarUrl: profile.avatar_url || "", username: getTikTokUsername(profile) }, scopes: session.tokens.scope || "" });
      } catch (error) {
        const expired = error instanceof TikTokSessionExpiredError;
        return json({
          error: expired ? "session_invalid" : "session_check_failed",
          detail: expired ? "TikTok authorization expired; reconnect account." : "Session service temporarily unavailable."
        }, expired ? 401 : 502);
      }
    }
    if (request.method === "POST" && url.pathname === "/v1/tiktok/logout") {
      const header = request.headers.get("authorization") || "";
      const token = header.startsWith("Bearer ") ? header.slice(7) : "";
      if (token.length < 32) return json({ error: "session_invalid" }, 401);
      await env.DB.prepare("DELETE FROM tiktok_sessions WHERE session_hash = ?").bind(await sha256(token)).run();
      return json({ ok: true });
    }
    return json({ error: "not_found" }, 404);
  }
};


/**
 * One Durable Object per connected TikTok account. WebSocket clients for the
 * same account share an isolated room; no account can address another room.
 * This is the Cloudflare relay foundation. TikTok event ingestion is a
 * separate upstream integration and is not fabricated by this class.
 */
export class GeozenLiveRoom {
  constructor(state, env) { this.state = state; this.env = env; }
  emptySnapshot() { return { current: null, queue: [], events: [], stats: { viewerCount: null, likeTotal: null, topLikers: [] }, listener: { state: "not_connected", username: null, error: null } }; }
  async fetch(request) {
    if (request.method === "POST") { let packet; try { packet = await request.json(); } catch { return new Response("invalid_json", { status: 400 }); } await this.applyPacket(packet, true); return new Response(null, { status: 204 }); }
    if (request.headers.get("Upgrade")?.toLowerCase() !== "websocket") return new Response("WebSocket upgrade required", { status: 426 });
    const pair = new WebSocketPair(); this.state.acceptWebSocket(pair[1]);
    const snapshot = await this.state.storage.get("snapshot") || this.emptySnapshot();
    const headerOpenId = request.headers.get("x-geozen-open-id");
    if (headerOpenId && snapshot.openId !== headerOpenId) {
      snapshot.openId = headerOpenId;
      await this.state.storage.put("snapshot", snapshot);
    }
    pair[1].send(JSON.stringify({ event: "queue_update", data: snapshot }));
    pair[1].send(JSON.stringify({ event: "live_history", data: snapshot.events.slice(0, 20) }));
    pair[1].send(JSON.stringify({ event: "live_stats", data: snapshot.stats }));
    return new Response(null, { status: 101, webSocket: pair[0] });
  }
  async webSocketMessage(socket, message) {
    if (typeof message !== "string" || message.length > 32768) { socket.close(1009, "Message too large"); return; }
    let packet; try { packet = JSON.parse(message); } catch { socket.send(JSON.stringify({ event: "relay_error", data: { error: "invalid_json" } })); return; }
    if (!["host_skip", "host_clear", "host_delete", "queue_update"].includes(String(packet.event || ""))) { socket.send(JSON.stringify({ event: "relay_error", data: { error: "event_not_allowed" } })); return; }
    await this.applyPacket(packet, false);
  }
  async applyPacket(packet, fromServer = false) {
    const event = String(packet?.event || ""); const data = packet?.data ?? {};
    const snapshot = await this.state.storage.get("snapshot") || this.emptySnapshot();
    if (fromServer && packet?.openId) snapshot.openId = String(packet.openId);
    const relayId = fromServer ? String(packet?.relayId || "") : "";
    const recentRelayIds = fromServer ? (await this.state.storage.get("recentRelayIds") || []) : [];
    if (relayId && recentRelayIds.includes(relayId)) return;
    const rememberRelayId = async () => {
      if (!relayId) return;
      recentRelayIds.push(relayId);
      if (recentRelayIds.length > 1024) recentRelayIds.shift();
      await this.state.storage.put("recentRelayIds", recentRelayIds);
    };
    if (event === "host_skip") snapshot.current = snapshot.queue.shift() || null;
    else if (event === "host_clear") { snapshot.current = null; snapshot.queue = []; }
    else if (event === "host_delete") snapshot.queue = snapshot.queue.filter(item => String(item.id) !== String(data.id ?? data));
    else if (event === "queue_update") { if (!data || typeof data !== "object" || !Array.isArray(data.queue)) return; snapshot.current = data.current ?? null; snapshot.queue = data.queue.slice(0, 20); if (fromServer && data.listener) snapshot.listener = data.listener; }
    else if (event === "live_event") {
      if (data?.id && snapshot.events.some(item => item?.id === data.id)) return;
      snapshot.events.unshift(data);
      snapshot.events = snapshot.events.slice(0, 100);
      if (data.type === "viewer" && data.viewerCount != null) snapshot.stats.viewerCount = data.viewerCount;
      if (data.type === "like" && data.likeTotal != null) snapshot.stats.likeTotal = data.likeTotal;
      this.broadcast({ event: "live_event", data });
      this.broadcast({ event: "live_history", data: snapshot.events.slice(0, 20) });
    }
    else if (event === "live_stats") {
      snapshot.stats = data && typeof data === "object" ? data : snapshot.stats;
      if (data?.sessionReset === true) {
        snapshot.events = [];
        this.broadcast({ event: "live_history", data: [] });
      }
    }
    else if (["song_request_accepted", "song_request_rejected", "song_command_result", "song_control", "song_settings"].includes(event)) {
      await rememberRelayId();
      this.broadcast({ event, data });
      return;
    }
    else return;
    await rememberRelayId();
    await this.state.storage.put("snapshot", snapshot);
    this.broadcast({ event: "queue_update", data: snapshot });
    if (["host_skip", "host_clear", "host_delete"].includes(event)) await this.forwardHostCommand(snapshot.openId, event, data);
    if (event === "live_stats") this.broadcast({ event, data: snapshot.stats });
  }
  async forwardHostCommand(openId, event, data) {
    const base = String(this.env.NODE_CONTROL_URL || "").replace(/\/+$/, "");
    const secret = String(this.env.RELAY_INGEST_SECRET || "");
    if (!base || !openId || secret.length < 32) return;
    try {
      const response = await fetch(base + "/internal/relay/command", {
        method: "POST", headers: { "content-type": "application/json", authorization: "Bearer " + secret },
        body: JSON.stringify({ openId, event, data })
      });
      if (!response.ok) console.error("GEOZEN Node control bridge returned", response.status);
    } catch (error) { console.error("GEOZEN Node control bridge failed", error); }
  }
  webSocketClose(socket) { try { socket.close(); } catch {} }
  webSocketError(socket) { try { socket.close(1011, "WebSocket error"); } catch {} }
  broadcast(packet) { const encoded = JSON.stringify(packet); for (const socket of this.state.getWebSockets()) { try { socket.send(encoded); } catch { try { socket.close(1011, "Relay send failed"); } catch {} } } }
}
