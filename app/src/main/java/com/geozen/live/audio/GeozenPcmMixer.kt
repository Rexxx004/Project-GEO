package com.geozen.live.audio

/**
 * Stateless PCM summing core for GEOZEN's three independently controlled LIVE buses.
 *
 * Input and output are interleaved signed 16-bit PCM samples with the same sample rate,
 * channel count and frame boundaries. The caller owns capture, timestamp alignment,
 * local playback and monitoring; this class only creates the encoder mix.
 */
class GeozenPcmMixer(
    initialMic: ChannelControl = ChannelControl(),
    initialGame: ChannelControl = ChannelControl(),
    initialMusic: ChannelControl = ChannelControl()
) {
    data class ChannelControl(
        val liveGain: Float = 1f,
        val liveMuted: Boolean = false
    ) {
        fun normalized() = copy(liveGain = liveGain.coerceIn(0f, 2f))
    }

    @Volatile private var mic = initialMic.normalized()
    @Volatile private var game = initialGame.normalized()
    @Volatile private var music = initialMusic.normalized()

    fun setMic(control: ChannelControl) { mic = control.normalized() }
    fun setGame(control: ChannelControl) { game = control.normalized() }
    fun setMusic(control: ChannelControl) { music = control.normalized() }

    /**
     * Mixes three synchronized PCM blocks. A null source is silence.
     * Inputs must have equal lengths; mismatched blocks are rejected instead of
     * silently truncating a source and causing timing drift.
     */
    fun mix(
        micPcm: ShortArray?,
        gamePcm: ShortArray?,
        musicPcm: ShortArray?
    ): ShortArray {
        val size = micPcm?.size ?: gamePcm?.size ?: musicPcm?.size ?: return ShortArray(0)
        require(
            (micPcm == null || micPcm.size == size) &&
            (gamePcm == null || gamePcm.size == size) &&
            (musicPcm == null || musicPcm.size == size)
        ) { "PCM blocks must have identical sample counts" }

        val micControl = mic
        val gameControl = game
        val musicControl = music
        val output = ShortArray(size)
        for (i in 0 until size) {
            var mixed = 0f
            if (!micControl.liveMuted) mixed += (micPcm?.get(i)?.toFloat() ?: 0f) * micControl.liveGain
            if (!gameControl.liveMuted) mixed += (gamePcm?.get(i)?.toFloat() ?: 0f) * gameControl.liveGain
            if (!musicControl.liveMuted) mixed += (musicPcm?.get(i)?.toFloat() ?: 0f) * musicControl.liveGain
            output[i] = mixed.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return output
    }
}
