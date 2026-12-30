package ru.tamada.ipc;

/**
 * Asynchronous events pushed from Raya (voice assistant: Mic + VAD + STT + SpeakerID + LLM)
 * back to Tamada.
 */
oneway interface IRayaCallback {
    /**
     * Fired when a guest finishes a spoken phrase.
     * eventJson format: ru.tamada.ipc.RayaTranscriptEvent.toJson()
     */
    void onTranscript(String eventJson);

    /**
     * Periodic ambient audio stats (silence duration, room energy / laughter level).
     * statsJson format: ru.tamada.ipc.RayaAmbientStats.toJson()
     */
    void onAmbientStats(String statsJson);

    /**
     * Fired when Raya finishes enrolling a guest's 10-second voice sample.
     */
    void onSpeakerEnrolled(String guestId, boolean success, String message);

    /**
     * Fired when Raya's local LLM finishes generating a host line or game prompt.
     */
    void onLlmResponse(String requestId, String responseText, boolean success, String errorMessage);

    /**
     * Non-fatal error notification from Raya.
     */
    void onError(String code, String message);
}
