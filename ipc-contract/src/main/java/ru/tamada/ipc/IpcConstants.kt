package ru.tamada.ipc

/**
 * Shared Android Intent actions and protocol constants for inter-app communication
 * between Tamada, Skaz (reader / TTS + SFX), and Raya (voice assistant / STT + LLM).
 */
object IpcConstants {
    const val PROTOCOL_VERSION = 1

    /** Intent action exported by Skaz's Bound Service implementing ISkazService. */
    const val ACTION_SKAZ_SERVICE = "ru.tamada.ipc.ACTION_SKAZ_SERVICE"

    /** Intent action exported by Raya's Bound Service implementing IRayaService. */
    const val ACTION_RAYA_SERVICE = "ru.tamada.ipc.ACTION_RAYA_SERVICE"

    /**
     * Optional custom permission to protect the IPC services across your own apps
     * (recommended protectionLevel="signature" if signed with the same keystore).
     */
    const val PERMISSION_IPC_ACCESS = "ru.tamada.permission.IPC_ACCESS"

    /** Standard SFX tags that Tamada emits and Skaz maps to audio files. */
    object Sfx {
        const val FANFARE = "fanfare"
        const val GLASS_CLINK = "glass_clink"
        const val DRUMROLL = "drumroll"
        const val BELL = "bell"
        const val MAGIC_CHIME = "magic_chime"
        const val TIMER_TICK = "timer_tick"
        const val APPLAUSE = "applause"
    }

    /** Standard voice personas that Skaz can map to local TTS voices. */
    object Voices {
        const val TAMADA = "tamada"
        const val DED_MOROZ = "ded_moroz"
        const val STORYTELLER = "storyteller"
    }
}
