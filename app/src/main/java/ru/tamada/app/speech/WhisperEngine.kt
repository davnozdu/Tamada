package ru.tamada.app.speech

import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig

/** Whisper is told the language: guessing it from one short word is what it does worst. */
internal class WhisperEngine(private val model: SpeechModel) {
    private var recognizer: OfflineRecognizer? = null
    private var language = ""

    @Synchronized
    fun recognize(samples: FloatArray, languageCode: String): String {
        val ready = recognizer ?: OfflineRecognizer(config = config(languageCode)).also { recognizer = it }
        if (language != languageCode) {
            ready.setConfig(config(languageCode))
            language = languageCode
        }
        val stream = ready.createStream()
        try {
            stream.acceptWaveform(samples, EndOfSpeech.RATE)
            ready.decode(stream)
            return ready.getResult(stream).text.trim()
        } finally {
            stream.release()
        }
    }

    /** Gives several hundred megabytes back. */
    @Synchronized
    fun release() {
        recognizer?.release()
        recognizer = null
        language = ""
    }

    private fun config(languageCode: String) = OfflineRecognizerConfig(
        modelConfig = OfflineModelConfig(
            whisper = OfflineWhisperModelConfig(
                encoder = model.encoder.absolutePath,
                decoder = model.decoder.absolutePath,
                language = languageCode
            ),
            tokens = model.tokens.absolutePath,
            modelType = "whisper",
            numThreads = 4
        )
    )
}
