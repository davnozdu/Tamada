package ru.tamada.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import ru.tamada.app.R
import ru.tamada.ipc.IpcConstants

/** Short effects: recordings lent by Skaz and, where there is none, Tamada's own, synthesized by tools/make_sfx.py. */
class BuiltInSfx(private val context: Context, private val lent: LentSounds) {

    /** @param leadMs how long speech waits: the tail of a sound may ring under the first word */
    internal enum class Sound(val id: String, val resId: Int, val leadMs: Long) {
        FANFARE(IpcConstants.Sfx.FANFARE, R.raw.sfx_fanfare, 1_700),
        GLASS_CLINK(IpcConstants.Sfx.GLASS_CLINK, R.raw.sfx_glass_clink, 800),
        DRUMROLL(IpcConstants.Sfx.DRUMROLL, R.raw.sfx_drumroll, 1_900),
        BELL(IpcConstants.Sfx.BELL, R.raw.sfx_bell, 900),
        MAGIC_CHIME(IpcConstants.Sfx.MAGIC_CHIME, R.raw.sfx_magic_chime, 1_000),
        TIMER_TICK(IpcConstants.Sfx.TIMER_TICK, R.raw.sfx_timer_tick, 1_100),
        APPLAUSE(IpcConstants.Sfx.APPLAUSE, R.raw.sfx_applause, 1_700),
        LAUGHTER(IpcConstants.Sfx.LAUGHTER, R.raw.sfx_laughter, 1_000),
        CHEERS(IpcConstants.Sfx.CHEERS, R.raw.sfx_cheers, 2_000),
        CORRECT(IpcConstants.Sfx.CORRECT, R.raw.sfx_correct, 600),
        WRONG(IpcConstants.Sfx.WRONG, R.raw.sfx_wrong, 650)
    }

    private var player: MediaPlayer? = null

    /** How long speech waits for the sound; null when there is no such sound. */
    fun leadMs(sfxId: String?): Long? = sfxId?.let { lent.find(it)?.leadMs ?: find(it)?.leadMs }

    fun has(sfxId: String): Boolean = leadMs(sfxId) != null

    @Synchronized
    fun play(sfxId: String, volume: Float = 0.9f) {
        val recording = lent.find(sfxId)?.file
        val sound = find(sfxId)
        if (recording == null && sound == null) return
        stop()
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        runCatching {
            val own = { sound?.let { MediaPlayer.create(context, it.resId, attributes, 0) } }
            val lentPlayer = recording?.let { MediaPlayer.create(context, Uri.fromFile(it), null, attributes, 0) }
            player = (lentPlayer ?: own())?.apply {
                setVolume(volume, volume)
                setOnCompletionListener(::release)
                start()
            }
        }.onFailure { Log.w(TAG, "$sfxId: ${it.message}") }
    }

    @Synchronized
    private fun release(finished: MediaPlayer) {
        finished.release()
        if (player === finished) player = null
    }

    @Synchronized
    fun stop() {
        player?.let { runCatching { it.release() } }
        player = null
    }

    companion object {
        private const val TAG = "BuiltInSfx"

        internal fun find(sfxId: String?): Sound? = Sound.entries.firstOrNull { it.id == sfxId }
    }
}
