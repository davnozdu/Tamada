package ru.tamada.ipc;

import ru.tamada.ipc.IRayaCallback;

/**
 * AIDL contract implemented by the Raya app (voice assistant).
 * Exposes local microphone listening (VAD + STT + Speaker ID) and local LLM generation
 * so Tamada does not duplicate audio/LLM models.
 */
interface IRayaService {
    /**
     * Register callback for STT transcripts, ambient silence stats, and LLM replies.
     */
    void registerCallback(IRayaCallback callback);

    void unregisterCallback(IRayaCallback callback);

    /**
     * Start listening to the room (VAD + STT + speaker matching).
     * configJson format: ru.tamada.ipc.RayaListenConfig.toJson()
     */
    void startListening(String configJson);

    /**
     * Pause/stop listening (e.g. while Skaz is speaking to avoid echo).
     */
    void stopListening();

    /**
     * Enroll a guest's voice embedding from a recorded 10-second audio sample.
     * audioUriOrPath can be a FileProvider URI or shared file path.
     */
    void enrollSpeaker(String guestId, String guestName, String audioUriOrPath);

    /**
     * Remove enrolled speaker embeddings (e.g., when starting a new party).
     */
    void clearEnrolledSpeakers();

    /**
     * Request local LLM generation inside Raya.
     * requestJson format: ru.tamada.ipc.RayaLlmRequest.toJson()
     */
    void generateReply(String requestJson);

    /**
     * Returns JSON status (active models, listening state, enrolled speaker count).
     */
    String getStatusJson();

    /**
     * Protocol version for forward compatibility (current = 1).
     */
    int getProtocolVersion();
}
