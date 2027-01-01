package ru.tamada.app.audio

/**
 * Tells talking from silence in a stream of 100 ms loudness readings (dBFS).
 *
 * Android calibrates the voice-recognition microphone so that 90 dB of sound reads about −22 dBFS,
 * with no automatic gain. Ordinary talk at a table, about 60 dB, therefore reads near −52 dBFS, and the line
 * between talk and silence has to follow the noise of the room instead of being a fixed number.
 */
class RoomSoundMeter {

    private val recent = FloatArray(WINDOW_CHUNKS)
    private var filled = 0
    private var next = 0
    private var noiseFloorDb = DEFAULT_FLOOR_DB

    private var silentChunks = 0
    private var voicedInRow = 0
    private var sinceReport = 0
    private var powerSum = 0.0

    /** Forgets the running silence, e.g. after the host's own line; the noise of the room stays known. */
    fun restartSilence() {
        silentChunks = 0
        voicedInRow = 0
        sinceReport = 0
        powerSum = 0.0
    }

    /** @return a report twice a second, null for the readings in between */
    fun onChunk(db: Float): LocalAudioMetrics? {
        recent[next] = db
        next = (next + 1) % WINDOW_CHUNKS
        if (filled < WINDOW_CHUNKS) filled++

        // One loud chunk is a fork on a plate; talking lasts at least two.
        voicedInRow = if (db > voiceThresholdDb()) voicedInRow + 1 else 0
        if (voicedInRow >= 2) silentChunks = 0 else silentChunks++

        powerSum += Math.pow(10.0, db / 10.0)
        if (++sinceReport < CHUNKS_PER_REPORT) return null
        val levelDb = (10.0 * Math.log10(powerSum / sinceReport)).toFloat()
        sinceReport = 0
        powerSum = 0.0
        updateNoiseFloor()

        val silenceSeconds = silentChunks / 10
        return LocalAudioMetrics(
            roomEnergyDb = levelDb,
            silenceSeconds = silenceSeconds,
            isVoiceDetected = silentChunks < CHUNKS_PER_REPORT,
            atmosphereLabel = when {
                levelDb > LIVELY_DB -> "Шумно / смех"
                silenceSeconds >= 15 -> "Затянувшаяся пауза"
                silenceSeconds >= 3 -> "Тихо за столом"
                else -> "Живой разговор"
            }
        )
    }

    /** Above the noise of the room, yet a crowd talking without a gap is never taken for the noise itself. */
    private fun voiceThresholdDb() = (noiseFloorDb + VOICE_OVER_NOISE_DB).coerceIn(-62f, -42f)

    private fun updateNoiseFloor() {
        if (filled < 20) return
        // The quietest tenth of the last half a minute: the gaps between words.
        noiseFloorDb = recent.copyOf(filled).also { it.sort() }[filled / 10]
    }

    companion object {
        /** About 78 dB of sound: laughter, cheers, everybody at once. */
        const val LIVELY_DB = -34f

        private const val WINDOW_CHUNKS = 300
        private const val CHUNKS_PER_REPORT = 5
        private const val VOICE_OVER_NOISE_DB = 9f
        private const val DEFAULT_FLOOR_DB = -60f
    }
}
