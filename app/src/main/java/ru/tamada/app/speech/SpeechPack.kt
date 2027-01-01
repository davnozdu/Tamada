package ru.tamada.app.speech

import ru.tamada.app.domain.PartyLanguage

/** One downloadable model of TinyASR and the languages of the party it understands. */
enum class SpeechPack(val titleRu: String, val languages: Set<PartyLanguage>, internal val file: SpeechFile) {
    RU_EN(
        "Русский и английский", setOf(PartyLanguage.RU, PartyLanguage.EN),
        SpeechFile("en-ru-uk.tzf", 33_400_935, "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53", 38_257_705)
    ),
    CS(
        "Чешский", setOf(PartyLanguage.CS),
        SpeechFile("pl-cs-sk.tzf", 31_813_763, "66ecf9a7b787e9dc77e8b1eb56357e38f309101ea8c531825b34961f8da891fd", 39_697_123)
    ),
    DE(
        "Немецкий", setOf(PartyLanguage.DE),
        SpeechFile("fr-de.tzf", 32_274_593, "bad824503ae2250abab9004e36e863746e540209e01200a2294314e185a6b226", 37_013_290)
    ),
    NL(
        "Нидерландский", setOf(PartyLanguage.NL),
        SpeechFile("nl-sv-no-da-is-af.tzf", 38_278_216, "f3953e13b986071c11fc333ae6d9ca973fc0a67e9364fb5203e4ac7082e8d234", 42_774_575)
    );

    val megabytes: Long get() = (file.packedBytes + 500_000) / 1_000_000

    internal val files: List<SpeechFile> get() = listOf(SpeechFile.VAD, file)

    companion object {
        /** @param languageTag such as "cs-CZ" */
        fun of(languageTag: String): SpeechPack? {
            val code = languageTag.substringBefore('-')
            return entries.firstOrNull { pack -> pack.languages.any { it.code.equals(code, ignoreCase = true) } }
        }
    }
}

/** A gzipped file of the model repository; [sha256] is of the packed file, [bytes] is the size after unpacking. */
internal data class SpeechFile(val name: String, val packedBytes: Long, val sha256: String, val bytes: Long) {
    companion object {
        /** Silero VAD (MIT): tells speech from noise for every pack. */
        val VAD = SpeechFile(
            "silero_vad.onnx", 1_936_861, "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13", 2_204_103
        )
    }
}
