package ru.tamada.ipc;

import ru.tamada.ipc.ISkazCallback;

/**
 * AIDL contract implemented by the Skaz app.
 * Any app (Tamada, Raya, etc.) binds to this service to speak text with
 * multi-voice switching and sound effects (SFX) without duplicating TTS engines.
 */
interface ISkazService {
    /**
     * Speak text (supports inline voice/SFX markup like "[sfx:fanfare] [voice:tamada] ...").
     * requestJson format: ru.tamada.ipc.SkazSpeakRequest.toJson()
     */
    void speak(String requestJson, ISkazCallback callback);

    /**
     * Play a standalone sound effect (e.g. "fanfare", "glass_clink", "drumroll", "bell").
     */
    void playSfx(String sfxId, float volume);

    /**
     * Immediately stop current playback and clear queued speech.
     */
    void stop();

    /**
     * Returns JSON array of available voice IDs in Skaz.
     */
    String listVoicesJson();

    /**
     * Returns JSON array of available SFX IDs in Skaz.
     */
    String listSfxJson();

    /**
     * True if Skaz is currently speaking or playing an announcement.
     */
    boolean isSpeaking();

    /**
     * Protocol version for forward compatibility (current = 1).
     */
    int getProtocolVersion();
}
