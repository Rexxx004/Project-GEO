package com.geozen.live

/**
 * Platform-independent song-request queue state for GEOZEN.
 *
 * This class deliberately does not scrape TikTok, download audio, or bypass
 * music-provider restrictions. Chat and catalog providers must be connected
 * through approved integrations; playback is handled by the Android player layer.
 */
data class SongRequestEntry(
    val id: String,
    val title: String,
    val artist: String = "",
    val requester: String,
    val source: String,
    val durationMs: Long? = null,
    val artworkUrl: String? = null,
    val mediaUri: String? = null
)

enum class SongRequestStatus {
    IDLE, PLAYING, PAUSED
}

data class SongRequestQueueState(
    val current: SongRequestEntry? = null,
    val upcoming: List<SongRequestEntry> = emptyList(),
    val status: SongRequestStatus = SongRequestStatus.IDLE,
    val volume: Float = 0.7f,
    val maxQueueSize: Int = 20
)

sealed interface SongRequestResult {
    data class Accepted(val state: SongRequestQueueState) : SongRequestResult
    data class Rejected(val reason: String) : SongRequestResult
}

/**
 * Small synchronized queue controller. UI and player integrations observe
 * the returned immutable state and perform actual playback separately.
 */
class SongRequestQueue(
    private val maxQueueSize: Int = 20,
    private val preventDuplicates: Boolean = true
) {
    private var state = SongRequestQueueState(maxQueueSize = maxQueueSize.coerceAtLeast(1))

    @Synchronized
    fun snapshot(): SongRequestQueueState = state

    @Synchronized
    fun enqueue(request: SongRequestEntry): SongRequestResult {
        if (request.title.isBlank() || request.requester.isBlank()) {
            return SongRequestResult.Rejected("Judul lagu dan nama peminta wajib tersedia.")
        }
        if (preventDuplicates && allRequests().any { it.id == request.id }) {
            return SongRequestResult.Rejected("Lagu sudah ada di antrean.")
        }
        if ((state.upcoming.size + (if (state.current == null) 0 else 1)) >= state.maxQueueSize) {
            return SongRequestResult.Rejected("Antrean lagu sudah penuh.")
        }

        state = if (state.current == null) {
            state.copy(current = request, status = SongRequestStatus.IDLE)
        } else {
            state.copy(upcoming = state.upcoming + request)
        }
        return SongRequestResult.Accepted(state)
    }

    @Synchronized
    fun approveNext(): SongRequestQueueState {
        if (state.current != null || state.upcoming.isEmpty()) return state
        state = state.copy(
            current = state.upcoming.first(),
            upcoming = state.upcoming.drop(1),
            status = SongRequestStatus.IDLE
        )
        return state
    }

    @Synchronized
    fun markPlaying(): SongRequestQueueState {
        if (state.current != null) state = state.copy(status = SongRequestStatus.PLAYING)
        return state
    }

    @Synchronized
    fun pause(): SongRequestQueueState {
        if (state.current != null && state.status == SongRequestStatus.PLAYING) {
            state = state.copy(status = SongRequestStatus.PAUSED)
        }
        return state
    }

    @Synchronized
    fun resume(): SongRequestQueueState = markPlaying()

    @Synchronized
    fun skip(): SongRequestQueueState {
        state = state.copy(
            current = state.upcoming.firstOrNull(),
            upcoming = state.upcoming.drop(1),
            status = SongRequestStatus.IDLE
        )
        return state
    }

    @Synchronized
    fun remove(requestId: String): SongRequestQueueState {
        state = if (state.current?.id == requestId) {
            state.copy(
                current = state.upcoming.firstOrNull(),
                upcoming = state.upcoming.drop(1),
                status = SongRequestStatus.IDLE
            )
        } else {
            state.copy(upcoming = state.upcoming.filterNot { it.id == requestId })
        }
        return state
    }

    @Synchronized
    fun move(requestId: String, newIndex: Int): SongRequestQueueState {
        val oldIndex = state.upcoming.indexOfFirst { it.id == requestId }
        if (oldIndex < 0 || state.upcoming.isEmpty()) return state
        val mutable = state.upcoming.toMutableList()
        val item = mutable.removeAt(oldIndex)
        mutable.add(newIndex.coerceIn(0, mutable.size), item)
        state = state.copy(upcoming = mutable)
        return state
    }

    @Synchronized
    fun clearUpcoming(): SongRequestQueueState {
        state = state.copy(upcoming = emptyList())
        return state
    }

    @Synchronized
    fun stop(): SongRequestQueueState {
        state = state.copy(current = null, status = SongRequestStatus.IDLE)
        return state
    }

    @Synchronized
    fun setVolume(volume: Float): SongRequestQueueState {
        state = state.copy(volume = volume.coerceIn(0f, 1f))
        return state
    }

    private fun allRequests(): List<SongRequestEntry> =
        listOfNotNull(state.current) + state.upcoming
}

/** Read the latest viewer request queue snapshot used by overlay previews. */
internal fun readSongRequestPreviewTitles(context: android.content.Context, limit: Int = 3): List<String> =
    runCatching {
        val raw = context.getSharedPreferences("geozen_remote_queue", android.content.Context.MODE_PRIVATE)
            .getString("snapshot", "{}").orEmpty()
        val queue = org.json.JSONObject(raw).optJSONArray("queue") ?: org.json.JSONArray()
        (0 until minOf(queue.length(), limit.coerceAtLeast(0))).mapNotNull { index ->
            queue.optJSONObject(index)?.optString("title")?.trim()?.takeIf { it.isNotBlank() }
        }
    }.getOrDefault(emptyList())
