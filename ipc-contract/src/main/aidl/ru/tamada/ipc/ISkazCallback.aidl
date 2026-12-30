package ru.tamada.ipc;

/**
 * Callback from Skaz (reader / TTS + SFX engine) back to the caller (e.g., Tamada).
 */
oneway interface ISkazCallback {
    void onSpeechStarted(String requestId);
    void onSpeechFinished(String requestId);
    void onError(String requestId, String errorMessage);
}
