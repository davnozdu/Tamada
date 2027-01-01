package ru.tamada.app.remote

import java.security.MessageDigest
import java.security.SecureRandom

/** Lets in only remotes that know the PIN shown on the Host; guessing it is slowed down per address. */
internal class PinGate(private val pin: String) {
    enum class Entry(val httpStatus: String) {
        ALLOWED("200 OK"),
        WRONG("401 Unauthorized"),
        LOCKED("429 Too Many Requests")
    }

    private class Misses(val count: Int, val lastAtMs: Long)

    private val misses = HashMap<String, Misses>()

    @Synchronized
    fun check(address: String, sentPin: String?, nowMs: Long): Entry {
        misses.values.removeAll { nowMs - it.lastAtMs >= LOCK_MS }
        val before = misses[address]?.count ?: 0
        if (before >= MAX_MISSES) return Entry.LOCKED
        if (sentPin != null && MessageDigest.isEqual(sentPin.toByteArray(), pin.toByteArray())) {
            misses.remove(address)
            return Entry.ALLOWED
        }
        // A remote that has not been given the PIN yet is not guessing.
        if (!sentPin.isNullOrEmpty()) misses[address] = Misses(before + 1, nowMs)
        return Entry.WRONG
    }

    companion object {
        const val MAX_MISSES = 5
        const val LOCK_MS = 60_000L

        fun newPin(): String = "%04d".format(SecureRandom().nextInt(10_000))
    }
}
