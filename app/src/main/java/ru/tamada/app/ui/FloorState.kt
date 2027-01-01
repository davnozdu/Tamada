package ru.tamada.app.ui

/** Who has the word at the table right now. */
sealed interface FloorState {
    data object Idle : FloorState

    data class AskingOpenFloor(
        val forChildPoem: Boolean = false,
        val askedAtMs: Long = System.currentTimeMillis()
    ) : FloorState

    data class ConfirmingGuest(
        val candidateName: String,
        val forChildPoem: Boolean = false,
        val askedAtMs: Long = System.currentTimeMillis()
    ) : FloorState

    data class GuestSpeaking(
        val guestName: String,
        val isChildPoem: Boolean = false,
        val startedAtMs: Long = System.currentTimeMillis()
    ) : FloorState {
        /**
         * The guest said something and then fell silent.
         * Someone still standing up with a glass has not finished: they have not started yet.
         */
        fun soundsFinished(nowMs: Long, silenceSeconds: Int): Boolean {
            val lastSoundAtMs = nowMs - silenceSeconds * 1000L
            return nowMs - startedAtMs > 8_000L && silenceSeconds >= 6 && lastSoundAtMs > startedAtMs + 1_500L
        }
    }

    /** An unanswered question or a guest who walked away must not keep the host silent for the whole evening. */
    fun hasExpired(nowMs: Long): Boolean = when (this) {
        is Idle -> false
        is AskingOpenFloor -> nowMs - askedAtMs > 90_000L
        is ConfirmingGuest -> nowMs - askedAtMs > 45_000L
        is GuestSpeaking -> nowMs - startedAtMs > 10 * 60_000L
    }
}
