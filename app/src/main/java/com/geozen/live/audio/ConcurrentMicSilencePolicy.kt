package com.geozen.live.audio

/**
 * Android exposes silence state per recording client. Only the probe's own flag
 * is evidence that this second AudioRecord was silenced by the system.
 */
internal object ConcurrentMicSilencePolicy {
    fun shouldFallback(ownClientSilenced: Boolean): Boolean = ownClientSilenced
}
