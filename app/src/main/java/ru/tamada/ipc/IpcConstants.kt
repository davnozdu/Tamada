package ru.tamada.ipc

/** Names of sounds, moods and voices that the whole app speaks in; what they mean for Skaz is decided in `ru.tamada.app.ipc`. */
object IpcConstants {
    object Sfx {
        const val FANFARE = "fanfare"
        const val GLASS_CLINK = "glass_clink"
        const val DRUMROLL = "drumroll"
        const val BELL = "bell"
        const val MAGIC_CHIME = "magic_chime"
        const val TIMER_TICK = "timer_tick"
        const val APPLAUSE = "applause"
        const val LAUGHTER = "laughter"
        const val CHEERS = "cheers"
        const val CORRECT = "correct"
        const val WRONG = "wrong"

        // Tamada has no recording of its own for these: they sound only when Skaz has lent one.
        const val DICE = "dice"
        const val COIN = "coin"
    }

    /** Also the words by which Plex is searched. */
    object MusicMoods {
        const val COZY_FESTIVE = "cozy festive jazz acoustic background"
        const val JOYFUL_PARTY = "happy upbeat holiday background music"
        const val DANCE_ENERGY = "energetic dance party pop music"
        const val KIDS_FUN = "playful cheerful kids holiday music"
    }

    object Voices {
        const val TAMADA = "tamada"
        const val DED_MOROZ = "ded_moroz"
    }
}
