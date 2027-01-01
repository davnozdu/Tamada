package ru.tamada.app.audio

/** One rule for how loud background music is at any moment, whichever player it comes from. */
object MusicVolume {
    const val DEFAULT = 0.55f
    private const val WHILE_HOST_SPEAKS = 0.14f
    private const val WHILE_GUEST_SPEAKS = 0.10f

    /** @param target the volume the current music was started with */
    fun effective(target: Float, hostSpeaking: Boolean, guestHasFloor: Boolean): Float = when {
        guestHasFloor -> minOf(target, WHILE_GUEST_SPEAKS)
        hostSpeaking -> minOf(target, WHILE_HOST_SPEAKS)
        else -> target
    }

    /** Share of the phone's maximum volume for a room: 45% when it is quiet (−60 dBFS), 88% at a loud party (−30). */
    fun phoneShareFor(roomEnergyDb: Float): Float =
        0.45f + ((roomEnergyDb + 60f) / 30f).coerceIn(0f, 1f) * 0.43f
}
