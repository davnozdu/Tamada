package ru.tamada.ipc;

import ru.tamada.ipc.ISkazCallback;

/**
 * AIDL contract implemented by the Skaz app (Protocol v2).
 * Any app (Tamada, Raya, etc.) binds to this service to speak text with
 * multi-voice switching, free-library SFX search/playback, and background music
 * with automatic ducking — without duplicating audio engines.
 */
interface ISkazService {
    /**
     * Speak text (supports inline voice/SFX markup like "[sfx:fanfare] [voice:tamada] ...").
     * requestJson format: ru.tamada.ipc.SkazSpeakRequest.toJson()
     */
    void speak(String requestJson, ISkazCallback callback);

    /**
     * Play a standard sound effect by ID (e.g. "fanfare", "glass_clink", "drumroll", "applause", "laughter").
     */
    void playSfx(String sfxId, float volume);

    /**
     * Search & play a sound effect from Skaz's free sound library by natural query
     * (e.g. "clinking wine glasses", "warm applause and laughter", "new year chimes").
     */
    void playSfxByQuery(String query, float volume);

    /**
     * Play looping background music from Skaz's free music library matching moodQuery
     * (e.g. "cozy festive jazz", "upbeat dance party", "calm acoustic lounge").
     */
    void playBackgroundMusic(String moodQuery, float volume);

    /**
     * Smoothly adjust background music volume (e.g. 0.15f for ducking while a guest speaks,
     * 0.55f during normal table atmosphere).
     */
    void setBackgroundMusicVolume(float volume);

    /**
     * Stop background music playback.
     */
    void stopBackgroundMusic();

    /**
     * Immediately stop current TTS speech and clear queued speech (barge-in).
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
     * Protocol version for forward compatibility (current = 2).
     */
    int getProtocolVersion();
}
