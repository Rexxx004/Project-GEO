package com.geozen.live

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.util.concurrent.TimeUnit

internal fun buildEulerWebSocketUrl(jwt: String, username: String): String {
    require(jwt.isNotBlank()) { "Euler JWT must not be blank" }
    require(username.isNotBlank()) { "TikTok username must not be blank" }
    val httpsUrl = "https://ws.eulerstream.com".toHttpUrl().newBuilder()
        .addQueryParameter("jwtKey", jwt)
        .addQueryParameter("uniqueId", username)
        .addQueryParameter("schemaVersion", "v1")
        .addQueryParameter("features.bundleEvents", "true")
        .addQueryParameter("features.normalizeUniqueId", "true")
        .addQueryParameter("features.syntheticPresence", "true")
        .build()
    return httpsUrl.toString().replaceFirst("https://", "wss://")
}

/**
 * Direct Android connection to Euler Stream.
 * The long-lived Euler API key never leaves Cloudflare; this client receives
 * a short-lived, creator-scoped JWT from GEOZEN's Worker.
 */
class EulerLiveConnection(
    private val workerBaseUrl: String,
    private val sessionToken: String,
    private val onState: (String, String) -> Unit,
    private val onEvent: (JSONObject) -> Unit
) : Closeable {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()
    @Volatile private var socket: WebSocket? = null
    @Volatile private var closed = false

    fun connect() {
        if (closed) return
        onState("connecting", "Meminta kredensial LIVE sementara dari GEOZEN…")
        val request = Request.Builder()
            .url(workerBaseUrl.trimEnd('/') + "/v1/live/euler-token")
            .header("Authorization", "Bearer $sessionToken")
            .post("{}".toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        client.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                if (!closed) onState("error", "Gagal meminta token Euler: ${e.message ?: "network error"}")
            }

            override fun onResponse(call: okhttp3.Call, response: Response) {
                try {
                    response.use {
                        val payload = runCatching { JSONObject(it.body?.string().orEmpty()) }.getOrNull()
                        if (!it.isSuccessful || payload == null) {
                            val reason = payload?.optString("error").orEmpty().ifBlank { "HTTP ${it.code}" }
                            if (!closed) onState("error", "Token Euler gagal: $reason")
                            return
                        }
                        val jwt = payload.optString("jwtKey")
                        val username = payload.optString("uniqueId")
                        if (jwt.isBlank() || username.isBlank()) {
                            if (!closed) onState("error", "Respons token Euler tidak lengkap.")
                            return
                        }
                        if (closed) return
                        val wsRequest = Request.Builder()
                            .url(buildEulerWebSocketUrl(jwt, username))
                            .build()
                        socket = client.newWebSocket(wsRequest, object : WebSocketListener() {
                            override fun onOpen(webSocket: WebSocket, response: Response) {
                                if (!closed) onState("connected", "Euler Stream terhubung ke LIVE @$username.")
                            }
                            override fun onMessage(webSocket: WebSocket, text: String) {
                                if (closed) return
                                val root = runCatching { JSONObject(text) }.getOrNull() ?: return
                                val bundled = root.optJSONArray("events")
                                if (bundled != null) {
                                    for (i in 0 until bundled.length()) bundled.optJSONObject(i)?.let(::dispatch)
                                } else dispatch(root)
                            }
                            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                                socket = null
                                if (!closed) onState("disconnected", "Euler menutup koneksi ($code): $reason")
                            }
                            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                                socket = null
                                if (!closed) onState("error", "Koneksi Euler gagal: ${response?.code ?: t.message}")
                            }
                        })
                    }
                } catch (error: Exception) {
                    if (!closed) {
                        val detail = error.message
                            ?.takeIf { it.isNotBlank() && !it.contains("jwtKey", ignoreCase = true) }
                            ?: error.javaClass.simpleName
                        onState("error", "Gagal menyiapkan koneksi Euler: $detail")
                    }
                }
            }
        })
    }

    private fun dispatch(raw: JSONObject) {
        val eventName = raw.optString("eventName",
            raw.optString("event", raw.optString("type", raw.optString("name"))))
        val source = raw.optJSONObject("data") ?: raw.optJSONObject("payload") ?: raw
        val user = source.optJSONObject("user") ?: source.optJSONObject("sender") ?: JSONObject()
        val nickname = user.optString("nickname",
            user.optString("displayName", user.optString("uniqueId", user.optString("unique_id", "Penonton"))))
        val username = user.optString("uniqueId", user.optString("unique_id", nickname))
        val normalized = JSONObject()
            .put("nickname", nickname)
            .put("username", username)
        val type = when {
            eventName.contains("ChatMessage", true) -> {
                normalized.put("text", source.optString("comment", source.optString("content", source.optString("text"))))
                "comment"
            }
            eventName.contains("GiftMessage", true) -> {
                val gift = source.optJSONObject("gift") ?: JSONObject()
                normalized.put("giftName", gift.optString("name", source.optString("giftName", "gift")))
                    .put("giftCount", source.optInt("repeatCount", source.optInt("giftCount", 1)))
                    .put("diamondCount", source.optInt("diamondCount", gift.optInt("diamondCount", 0)))
                "gift"
            }
            eventName.contains("LikeMessage", true) -> {
                normalized.put("likeCount", source.optLong("count", source.optLong("likeCount", 1L)))
                    .put("likeTotal", source.optLong("total", source.optLong("totalLikeCount", -1L)))
                "like"
            }
            eventName.contains("MemberMessage", true) -> "join"
            eventName.contains("SocialMessage", true) -> {
                val action = source.optInt("shareType", source.optInt("actionType", 0))
                if (action == 1) "share" else "follow"
            }
            eventName.contains("Question", true) -> {
                normalized.put("text", source.optString("questionText", source.optString("content")))
                "question"
            }
            else -> return
        }
        normalized.put("type", type)
        onEvent(JSONObject().put("event", "live_event").put("data", normalized))
    }

    override fun close() {
        closed = true
        socket?.close(1000, "GEOZEN LIVE ended")
        socket = null
        client.dispatcher.cancelAll()
        client.connectionPool.evictAll()
    }
}
