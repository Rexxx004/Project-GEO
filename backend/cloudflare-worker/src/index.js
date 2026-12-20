const JSON_HEADERS = {
  "content-type": "application/json; charset=utf-8",
  "cache-control": "no-store",
  "access-control-allow-origin": "*",
  "access-control-allow-methods": "GET, POST, OPTIONS",
  "access-control-allow-headers": "Content-Type, Authorization, X-Euler-Signature, X-Relay-Secret",
};

function timingSafeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string") return false;
  let mismatch = a.length ^ b.length;
  for (let i = 0; i < Math.min(a.length, b.length); i++) {
    mismatch |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return mismatch === 0;
}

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
async function getProfile(accessToken) {
  const response = await fetch("https://open.tiktokapis.com/v2/user/info/?fields=open_id,display_name,avatar_url", {
    headers: { authorization: `Bearer ${accessToken}` }
  });
  const data = await response.json();
  if (!response.ok || data.error?.code && data.error.code !== "ok") throw new Error("TikTok profile request failed");
  return data.data?.user || {};
}
async function refreshIfNeeded(env, row, tokenData) {
  if (Number(row.access_expires_at) - Date.now() > 5 * 60 * 1000) return tokenData;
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
  if (!response.ok || next.error || !next.access_token) throw new Error("TikTok token refresh failed; reconnect account");
  return next;
}
async function requireSession(request, env) {
  const header = request.headers.get("authorization") || "";
  const token = header.startsWith("Bearer ") ? header.slice(7) : "";
  if (token.length < 32) return null;
  const hash = await sha256(token);
  const row = await env.DB.prepare("SELECT session_hash, encrypted_tokens, access_expires_at, refresh_expires_at FROM tiktok_sessions WHERE session_hash = ? AND refresh_expires_at > ?").bind(hash, Date.now()).first();
  if (!row) return null;
  let tokens = await decrypt(row.encrypted_tokens, env.TOKEN_ENCRYPTION_KEY);
  tokens = await refreshIfNeeded(env, row, tokens);
  const now = Date.now();
  await env.DB.prepare("UPDATE tiktok_sessions SET encrypted_tokens = ?, access_expires_at = ?, refresh_expires_at = ?, updated_at = ? WHERE session_hash = ?")
    .bind(await encrypt(tokens, env.TOKEN_ENCRYPTION_KEY), now + Number(tokens.expires_in) * 1000, now + Number(tokens.refresh_expires_in) * 1000, now, hash).run();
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
<h2>1. Information we process</h2><p>When you choose to connect TikTok, GEOZEN may receive the authorization information returned by TikTok and basic profile fields permitted by your granted scope, such as TikTok open ID, display name, and profile image URL. GEOZEN also creates an application session token.</p>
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

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: JSON_HEADERS });
    }

    // Euler Stream / relay ingest receiver (uses RELAY_INGEST_SECRET secret in Cloudflare Worker).
    if (request.method === "POST" && (url.pathname === "/webhooks/euler" || url.pathname === "/v1/live/ingest")) {
      if (!env.DB) return json({ error: "db_not_configured" }, 503);
      const rawBody = await request.text();
      if (rawBody.length > 256000) return json({ error: "payload_too_large" }, 413);
      const relaySecret = env.RELAY_INGEST_SECRET || env.EULER_WEBHOOK_SECRET || "";
      if (relaySecret) {
        const auth = request.headers.get("authorization") || "";
        const bearer = auth.startsWith("Bearer ") ? auth.slice(7).trim() : "";
        const headerSecret = (request.headers.get("x-relay-secret") || "").trim();
        const provided = bearer || headerSecret;
        if (!provided || !timingSafeEqual(provided, relaySecret)) {
          return json({ error: "invalid_relay_secret" }, 401);
        }
      }
      let payload;
      try {
        payload = JSON.parse(rawBody);
      } catch {
        return json({ error: "invalid_json" }, 400);
      }
      await env.DB.prepare(`
        CREATE TABLE IF NOT EXISTS tiktok_webhook_events (
          log_id TEXT PRIMARY KEY,
          event_type TEXT NOT NULL,
          payload_json TEXT NOT NULL,
          received_at INTEGER NOT NULL
        )
      `).run();
      const eventType = String(payload.event || payload.type || "euler_event").slice(0, 120);
      const id = String(payload.id || payload.eventId || await sha256(Date.now() + "." + rawBody));
      await env.DB.prepare(
        "INSERT OR IGNORE INTO tiktok_webhook_events (log_id, event_type, payload_json, received_at) VALUES (?, ?, ?, ?)"
      ).bind(id, eventType, rawBody, Date.now()).run();
      return json({ ok: true, received: true });
    }

    // Poll recent normalized TikTok LIVE / Euler Stream events stored in D1.
    if (request.method === "GET" && url.pathname === "/v1/live/events") {
      if (!env.DB) return json({ events: [], configured: false });
      const since = Math.max(0, Number(url.searchParams.get("since") || 0));
      const limit = Math.max(1, Math.min(50, Number(url.searchParams.get("limit") || 25)));
      try {
        await env.DB.prepare(`
          CREATE TABLE IF NOT EXISTS tiktok_webhook_events (
            log_id TEXT PRIMARY KEY,
            event_type TEXT NOT NULL,
            payload_json TEXT NOT NULL,
            received_at INTEGER NOT NULL
          )
        `).run();
        const rows = await env.DB.prepare(
          "SELECT log_id, event_type, payload_json, received_at FROM tiktok_webhook_events WHERE received_at > ? ORDER BY received_at ASC LIMIT ?"
        ).bind(since, limit).all();
        const events = (rows.results || []).map(row => {
          let p = {};
          try { p = JSON.parse(row.payload_json); } catch {}
          return {
            id: row.log_id,
            type: String(p.type || p.event || row.event_type || "comment").toLowerCase(),
            username: p.username || p.uniqueId || p.user?.uniqueId || "viewer",
            nickname: p.nickname || p.user?.nickname || p.username || "Viewer",
            text: p.text || p.comment || p.content || "",
            giftName: p.giftName || p.gift?.name || "",
            giftCount: Number(p.giftCount || p.repeatCount || 0),
            viewerCount: typeof p.viewerCount === "number" ? p.viewerCount : null,
            likeTotal: typeof p.likeTotal === "number" ? p.likeTotal : null,
            timestamp: Number(row.received_at),
          };
        });
        return json({ ok: true, configured: true, events });
      } catch (error) {
        return json({ ok: false, events: [], error: error instanceof Error ? error.message : "query_failed" }, 500);
      }
    }

    // Check live room status via Euler Stream API (uses server-side EULER_API_KEY secret).
    if (request.method === "GET" && url.pathname === "/v1/live/status") {
      const uniqueId = String(url.searchParams.get("uniqueId") || "").replace(/^@/, "").trim();
      if (!uniqueId) return json({ ok: false, error: "missing_uniqueId" }, 400);
      const eulerApiKey = env.EULER_API_KEY || env.EULER_STREAM_API_KEY || "";
      if (!eulerApiKey) {
        return json({
          ok: true,
          configured: false,
          uniqueId,
          message: "Set EULER_API_KEY in Cloudflare Worker secrets to enable direct Euler Stream status checks."
        });
      }
      try {
        const eulerUrl = `https://tiktok.eulerstream.com/webcast/room_info?uniqueId=${encodeURIComponent(uniqueId)}`;
        const resp = await fetch(eulerUrl, {
          headers: {
            "x-api-key": eulerApiKey,
            "accept": "application/json",
          },
        });
        const data = await resp.json().catch(() => ({}));
        return json({ ok: resp.ok, configured: true, uniqueId, status: resp.status, data }, resp.ok ? 200 : 502);
      } catch (error) {
        return json({ ok: false, configured: true, uniqueId, error: error instanceof Error ? error.message : "euler_request_failed" }, 502);
      }
    }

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
    if (request.method === "GET" && url.pathname === "/oauth/tiktok/start") {
      if (!env.TIKTOK_CLIENT_KEY || !env.TIKTOK_CLIENT_SECRET || !webRedirectUri(env)) return htmlResult("GEOZEN Login belum siap", "Konfigurasi Login Kit Web di backend belum lengkap.");
      const state = randomToken();
      const signature = await signState(state, env.TIKTOK_CLIENT_SECRET);
      const authorize = new URL("https://www.tiktok.com/v2/auth/authorize/");
      authorize.search = new URLSearchParams({
        client_key: env.TIKTOK_CLIENT_KEY,
        response_type: "code",
        scope: "user.info.basic",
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
        const profile = await getProfile(tokens.access_token);
        const now = Date.now();
        const sessionToken = randomToken();
        const sessionHash = await sha256(sessionToken);
        await env.DB.prepare("INSERT INTO tiktok_sessions (session_hash, encrypted_tokens, access_expires_at, refresh_expires_at, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?)")
          .bind(sessionHash, await encrypt(tokens, env.TOKEN_ENCRYPTION_KEY), now + Number(tokens.expires_in) * 1000, now + Number(tokens.refresh_expires_in) * 1000, now, now).run();
        await env.DB.prepare("CREATE TABLE IF NOT EXISTS tiktok_oauth_tickets (ticket_hash TEXT PRIMARY KEY, encrypted_payload TEXT NOT NULL, expires_at INTEGER NOT NULL)").run();
        const ticket = randomToken();
        await env.DB.prepare("INSERT INTO tiktok_oauth_tickets (ticket_hash, encrypted_payload, expires_at) VALUES (?, ?, ?)")
          .bind(await sha256(ticket), await encrypt({ sessionToken, profile: { openId: profile.open_id || tokens.open_id, displayName: profile.display_name || "", avatarUrl: profile.avatar_url || "" } }, env.TOKEN_ENCRYPTION_KEY), now + 2 * 60 * 1000).run();
        const deepLink = `geozen://oauth/tiktok/callback?ticket=${ticket}`;
        const page = `<!doctype html><html lang="id"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>TikTok terhubung — GEOZEN</title><body style="font:16px system-ui;max-width:520px;margin:15vh auto;padding:24px;color:#211d1b"><h2>TikTok berhasil terhubung</h2><p>Akun TikTok berhasil diotorisasi. Kembali ke GEOZEN untuk menyelesaikan proses.</p><p><a href="${deepLink}">Kembali ke GEOZEN</a></p><script>location.replace("${deepLink}")</script></body></html>`;
        return new Response(page, { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store", "set-cookie": clearCookie }});
      } catch {
        return new Response(htmlResult("Login TikTok gagal", "Terjadi kesalahan saat menghubungkan akun. Silakan coba lagi.").body, { status: 500, headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store", "set-cookie": clearCookie }});
      }
    }
    if (request.method === "GET" && url.pathname === "/health") {
      return json({
        ok: true,
        service: "geozen-oauth",
        configured: Boolean(env.TIKTOK_CLIENT_KEY && env.TIKTOK_CLIENT_SECRET && env.TIKTOK_REDIRECT_URI && env.TOKEN_ENCRYPTION_KEY && env.DB),
        eulerConfigured: Boolean(env.EULER_API_KEY || env.EULER_STREAM_API_KEY),
        relayConfigured: Boolean(env.RELAY_INGEST_SECRET || env.EULER_WEBHOOK_SECRET),
        dbConfigured: Boolean(env.DB),
      });
    }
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
        const profile = await getProfile(tokens.access_token);
        const sessionToken = randomToken();
        const sessionHash = await sha256(sessionToken);
        const now = Date.now();
        await env.DB.prepare("INSERT INTO tiktok_sessions (session_hash, encrypted_tokens, access_expires_at, refresh_expires_at, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?)")
          .bind(sessionHash, await encrypt(tokens, env.TOKEN_ENCRYPTION_KEY), now + Number(tokens.expires_in) * 1000, now + Number(tokens.refresh_expires_in) * 1000, now, now).run();
        return json({ sessionToken, profile: { openId: profile.open_id || tokens.open_id, displayName: profile.display_name || "", avatarUrl: profile.avatar_url || "" }, scopes: tokens.scope || "", expiresIn: tokens.expires_in });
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
        const profile = await getProfile(session.tokens.access_token);
        return json({ connected: true, profile: { openId: profile.open_id || session.tokens.open_id, displayName: profile.display_name || "", avatarUrl: profile.avatar_url || "" }, scopes: session.tokens.scope || "" });
      } catch (error) {
        return json({ error: "session_check_failed", detail: error instanceof Error ? error.message : "Unexpected error" }, 401);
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
