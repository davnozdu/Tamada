package ru.tamada.app.storage

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.util.Calendar
import java.util.Locale

data class VerifiedFact(
    val source: String,
    val title: String,
    val text: String
)

data class BookImportResult(
    val fileName: String,
    val chunksCount: Int
)

/**
 * Provides verified factual grounding for AI game generation:
 * 1) Live Wikipedia REST API (random encyclopedic articles + "On This Day" history events, free, no API key)
 * 2) User-imported local books / encyclopedias (.txt / .md) stored in filesDir/knowledge_books/
 */
class KnowledgeSourceManager(private val context: Context) {

    private val booksDir = File(context.filesDir, "knowledge_books").apply { mkdirs() }

    fun listImportedBooks(): List<String> =
        booksDir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted().orEmpty()

    fun clearImportedBooks() {
        booksDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    suspend fun importBookFromUri(uri: Uri): BookImportResult? = withContext(Dispatchers.IO) {
        runCatching {
            val rawName = resolveDisplayName(uri) ?: "book_${System.currentTimeMillis()}.txt"
            val safeName = rawName.replace(Regex("[^a-zA-Zа-яА-ЯёЁ0-9._-]"), "_")
            val text = context.contentResolver.openInputStream(uri)?.use { decodeText(it.readBytes()) }.orEmpty()
            if (text.isBlank()) return@runCatching null

            val dest = File(booksDir, safeName)
            dest.writeText(text, Charsets.UTF_8)
            val chunks = splitIntoPassages(text)
            BookImportResult(fileName = safeName, chunksCount = chunks.size)
        }.getOrNull()
    }

    suspend fun sampleBookPassages(count: Int = 6): List<VerifiedFact> = withContext(Dispatchers.IO) {
        val files = booksDir.listFiles()?.filter { it.isFile }.orEmpty()
        if (files.isEmpty()) return@withContext emptyList()
        val allPassages = mutableListOf<VerifiedFact>()
        for (file in files) {
            val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: continue
            val passages = splitIntoPassages(text)
            passages.forEach { p ->
                allPassages.add(
                    VerifiedFact(
                        source = "Книга «${file.nameWithoutExtension}»",
                        title = file.nameWithoutExtension,
                        text = p
                    )
                )
            }
        }
        allPassages.shuffled().take(count)
    }

    /**
     * Fetches verified random articles + historical "On This Day" events from Wikipedia REST API.
     * Supports ru, en, cs, de, nl (and any Wikipedia language code).
     */
    suspend fun fetchWikipediaFacts(
        langCode: String = "ru",
        count: Int = 8
    ): List<VerifiedFact> = withContext(Dispatchers.IO) {
        val lang = langCode.lowercase(Locale.ROOT).take(2).ifBlank { "ru" }
        val results = mutableListOf<VerifiedFact>()

        // 1) Fetch random verified summaries
        val maxAttempts = (count * 2).coerceAtMost(20)
        var attempts = 0
        while (results.size < count && attempts < maxAttempts) {
            attempts++
            val fact = fetchOneRandomSummary(lang)
            if (fact != null && results.none { it.title == fact.title }) {
                results.add(fact)
            }
        }

        // 2) Add 2 real historical events from "On This Day" if available
        val onThisDay = fetchOnThisDayEvents(lang, limit = 2)
        results.addAll(onThisDay)
        results
    }

    private fun fetchOneRandomSummary(lang: String): VerifiedFact? {
        return runCatching {
            val url = URL("https://$lang.wikipedia.org/api/rest_v1/page/random/summary")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "TamadaPartyHost/1.0 (https://github.com/davnozdu/Tamada)")
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return@runCatching null
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()

            val json = JSONObject(body)
            val type = json.optString("type", "")
            if (type == "disambiguation") return@runCatching null
            val title = json.optString("title", "").trim()
            val extract = json.optString("extract", "").trim()
            if (title.isBlank() || extract.length < 90) return@runCatching null

            VerifiedFact(
                source = "Википедия ($lang): «$title»",
                title = title,
                text = extract.take(480)
            )
        }.getOrNull()
    }

    private fun fetchOnThisDayEvents(lang: String, limit: Int): List<VerifiedFact> {
        return runCatching {
            val cal = Calendar.getInstance()
            val mm = String.format(Locale.US, "%02d", cal.get(Calendar.MONTH) + 1)
            val dd = String.format(Locale.US, "%02d", cal.get(Calendar.DAY_OF_MONTH))
            val url = URL("https://$lang.wikipedia.org/api/rest_v1/feed/onthisday/events/$mm/$dd")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "TamadaPartyHost/1.0 (https://github.com/davnozdu/Tamada)")
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return@runCatching emptyList()
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()

            val arr = JSONObject(body).optJSONArray("events") ?: return@runCatching emptyList()
            val out = mutableListOf<VerifiedFact>()
            val indices = (0 until arr.length()).shuffled().take(limit)
            for (idx in indices) {
                val obj = arr.optJSONObject(idx) ?: continue
                val year = obj.optInt("year", 0)
                val text = obj.optString("text", "").trim()
                if (year > 0 && text.length > 30) {
                    out.add(
                        VerifiedFact(
                            source = "Википедия ($lang, история $year г.)",
                            title = "Событие $year года",
                            text = "В $year году: $text".take(420)
                        )
                    )
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun splitIntoPassages(text: String): List<String> {
        val rawParagraphs = text.split(Regex("\\r?\\n\\s*\\r?\\n"))
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.length >= 80 }
        val result = mutableListOf<String>()
        for (p in rawParagraphs) {
            if (p.length <= 550) {
                result.add(p)
            } else {
                var start = 0
                while (start < p.length) {
                    val end = (start + 500).coerceAtMost(p.length)
                    result.add(p.substring(start, end).trim())
                    start = end
                }
            }
        }
        return result
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    companion object {
        /** Many Russian .txt books are still in Windows-1251; read as UTF-8 they turn into question marks. */
        internal fun decodeText(bytes: ByteArray): String {
            fun startsWith(vararg bom: Int) = bytes.size >= bom.size && bom.indices.all { bytes[it] == bom[it].toByte() }
            if (startsWith(0xFF, 0xFE) || startsWith(0xFE, 0xFF)) return String(bytes, Charsets.UTF_16)
            val utf8 = try {
                Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString() // strict: reports bad bytes
            } catch (_: CharacterCodingException) {
                null
            }
            return (utf8 ?: String(bytes, Charset.forName("windows-1251"))).removePrefix("\uFEFF")
        }
    }
}
