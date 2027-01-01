package ru.tamada.app.audio

/**
 * Tells a guest talking over Tamada from Tamada's own voice coming back into the microphone.
 * The phone hears itself, so a fixed loudness threshold would make the host interrupt itself:
 * the first moments of each line show how loud the echo is, and only something clearly louder counts.
 */
class BargeInDetector(
    private val calibrationChunks: Int = 15,
    private val chunksToTrigger: Int = 3,
    private val marginDb: Float = 6f,
    private val floorDb: Float = RoomSoundMeter.LIVELY_DB
) {
    private var heard = 0
    private var echoPeakDb = Float.NEGATIVE_INFINITY
    private var loudChunks = 0

    /** Call when the host starts a new line. */
    fun reset() {
        heard = 0
        echoPeakDb = Float.NEGATIVE_INFINITY
        loudChunks = 0
    }

    /** Feeds the level of one ~100 ms chunk; true once when a guest has spoken over the host long enough. */
    fun onChunk(db: Float): Boolean {
        if (heard < calibrationChunks) {
            heard++
            echoPeakDb = maxOf(echoPeakDb, db)
            return false
        }
        if (db <= maxOf(floorDb, echoPeakDb + marginDb)) {
            loudChunks = 0
            return false
        }
        loudChunks++
        if (loudChunks < chunksToTrigger) return false
        loudChunks = 0
        return true
    }
}
