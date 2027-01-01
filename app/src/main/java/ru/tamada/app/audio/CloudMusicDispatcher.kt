package ru.tamada.app.audio

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.KeyEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import ru.tamada.app.ipc.SkazBridge
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

enum class CloudMusicService(
    val labelRu: String,
    val packageName: String?
) {
    NONE("🔇 Без музыки", null),
    SKAZ("🎵 Skaz", null),
    PLEX("🟠 Plex", "com.plexapp.android"),
    YOUTUBE_MUSIC("▶️ YouTube Music", "com.google.android.apps.youtube.music"),
    SPOTIFY("🟢 Spotify", "com.spotify.music"),
    APPLE_MUSIC("🍎 Apple Music", "com.apple.android.music");

    /** Such a player covers Tamada and takes its camera and microphone away. */
    val opensAnotherApp: Boolean get() = this == YOUTUBE_MUSIC || this == SPOTIFY || this == APPLE_MUSIC

    companion object {
        /** A player that opens another app is never a default. */
        fun default(plex: PlexConfig): CloudMusicService =
            if (plex.serverUrl.isNotBlank() && plex.token.isNotBlank()) PLEX else NONE
    }
}

data class PlexConfig(
    val serverUrl: String = "",
    val token: String = ""
)

class PlexConfigStore(context: Context) {
    private val prefs = context.getSharedPreferences("tamada_plex_config", Context.MODE_PRIVATE)
    fun load(): PlexConfig = PlexConfig(
        serverUrl = prefs.getString("server_url", "") ?: "",
        token = prefs.getString("token", "") ?: ""
    )
    fun save(cfg: PlexConfig) {
        prefs.edit()
            .putString("server_url", cfg.serverUrl.trim().trimEnd('/'))
            .putString("token", cfg.token.trim())
            .apply()
    }
}

data class PlexPlayResult(
    val started: Boolean,
    val trackTitle: String? = null,
    val errorMessage: String? = null,
    val cancelled: Boolean = false
)

data class CloudTrackInfo(
    val trackName: String,
    val artistName: String,
    val genre: String,
    val appleUrl: String?
) {
    fun displayTitle(): String = "$artistName — $trackName"
}

/**
 * Cloud music lookup (free iTunes Search API, no keys required) and playback launcher
 * for YouTube Music, Spotify, and Apple Music via Android MediaStore play-from-search
 * and deep-links, plus universal MediaSession pause when a guest takes the floor.
 */
class CloudMusicDispatcher(private val context: Context) {

    private var plexPlayer: MediaPlayer? = null
    private var plexRequest = 0

    /** Called on the main thread when a track of Plex or Skaz has played to its end. */
    var onTrackFinished: () -> Unit = {}

    suspend fun testPlexServer(serverUrl: String, token: String): Result<String> = withContext(Dispatchers.IO) {
        val base = serverUrl.trim().trimEnd('/')
        val tok = token.trim()
        if (base.isBlank() || tok.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Укажите URL сервера Plex и X-Plex-Token"))
        }
        runCatching {
            val url = URL("$base/library/sections?X-Plex-Token=${URLEncoder.encode(tok, "UTF-8")}")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) {
                val code = conn.responseCode
                conn.disconnect()
                error("Plex HTTP $code")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()
            val container = JSONObject(body).optJSONObject("MediaContainer")
            val dirs = container?.optJSONArray("Directory")
            var musicLibs = 0
            if (dirs != null) {
                for (i in 0 until dirs.length()) {
                    if (dirs.optJSONObject(i)?.optString("type") == "artist") musicLibs++
                }
            }
            val title = container?.optString("title1", "Plex Server") ?: "Plex Server"
            "✅ Подключено к «$title» (музыкальных библиотек: $musicLibs)"
        }
    }

    /**
     * Searches the user's personal Plex Media Server:
     * 1) First tries exact Track/Artist search (/search?query=...&type=10)
     * 2) If query is a mood/genre/decade (e.g., "джаз", "танцы", "90-е", "спокойный") or no direct title hit,
     *    fetches shuffled tracks from the Plex music library and filters by Plex metadata (Genre / Mood / Year)!
     * Streams the matched track 100% in the background via Android MediaPlayer (zero screen activation!).
     */
    suspend fun searchAndPlayPlexInBackground(
        serverUrl: String,
        token: String,
        query: String,
        volume: Float = 0.65f
    ): PlexPlayResult = withContext(Dispatchers.IO) {
        val base = serverUrl.trim().trimEnd('/')
        val tok = token.trim()
        if (base.isBlank() || tok.isBlank()) {
            return@withContext PlexPlayResult(false, errorMessage = "Настройте Plex URL и токен в ⚙️ Настройках")
        }
        val request = beginPlexRequest()
        runCatching {
            val encodedTok = URLEncoder.encode(tok, "UTF-8")
            val trimmedQ = query.trim()

            // 1) Direct track/artist search
            var trackObj = findPlexTrackDirect(base, encodedTok, trimmedQ)

            // 2) Metadata-based selection (Genre / Mood / Decade) from Plex music library
            if (trackObj == null) {
                trackObj = findPlexTrackByMetadata(base, encodedTok, trimmedQ)
            }

            if (trackObj == null) {
                return@runCatching PlexPlayResult(false, errorMessage = "В библиотеке Plex не найдено подходящих треков для «$trimmedQ»")
            }

            val title = trackObj.optString("title", trimmedQ)
            val artist = trackObj.optString("grandparentTitle", "").ifBlank {
                trackObj.optString("originalTitle", "")
            }
            val year = trackObj.optInt("parentYear", trackObj.optInt("year", 0))
            val partKey = trackObj.optJSONArray("Media")
                ?.optJSONObject(0)
                ?.optJSONArray("Part")
                ?.optJSONObject(0)
                ?.optString("key", "")
                .orEmpty()
            if (partKey.isBlank()) {
                return@runCatching PlexPlayResult(false, errorMessage = "Не удалось получить аудиопоток Plex")
            }

            val streamUrl = "$base$partKey?X-Plex-Token=$encodedTok"
            val mp = preparedPlayer(volume) { setDataSource(streamUrl) }
            if (!startIfStillWanted(mp, request)) {
                return@runCatching PlexPlayResult(false, cancelled = true, errorMessage = "Музыку уже остановили")
            }
            val yearSuffix = if (year > 1900) " ($year)" else ""
            val fullTitle = if (artist.isNotBlank()) "$artist — $title$yearSuffix" else "$title$yearSuffix"
            PlexPlayResult(started = true, trackTitle = fullTitle)
        }.getOrElse { e ->
            PlexPlayResult(false, errorMessage = e.message ?: "Ошибка воспроизведения Plex")
        }
    }

    /**
     * Plays a track lent by Skaz in the place of a Plex one, with the same volume and the same stop.
     * @param fetch finds the track, which may take a download
     */
    suspend fun playLentInBackground(volume: Float, fetch: suspend () -> SkazBridge.Track?): PlexPlayResult = withContext(Dispatchers.IO) {
        val request = beginPlexRequest()
        val track = fetch() ?: return@withContext PlexPlayResult(
            false, cancelled = !isCurrent(request), errorMessage = "музыка Skaz ещё не скачана, нужен интернет"
        )
        runCatching {
            val mp = track.file.use { file -> preparedPlayer(volume) { setDataSource(file.fileDescriptor) } }
            if (startIfStillWanted(mp, request)) {
                PlexPlayResult(started = true, trackTitle = track.title)
            } else {
                PlexPlayResult(false, cancelled = true, errorMessage = "Музыку уже остановили")
            }
        }.getOrElse { PlexPlayResult(false, errorMessage = it.message ?: "трек не открылся") }
    }

    private fun preparedPlayer(volume: Float, open: MediaPlayer.() -> Unit): MediaPlayer {
        val level = volume.coerceIn(0.05f, 1f)
        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            mp.open()
            mp.setVolume(level, level)
            mp.setOnCompletionListener {
                if (releaseIfCurrent(mp)) onTrackFinished()
            }
            mp.prepare()
        } catch (e: Exception) {
            mp.release()
            throw e
        }
        return mp
    }

    private fun findPlexTrackDirect(base: String, encodedTok: String, query: String): JSONObject? {
        val (artist, title) = splitArtistAndTitle(query)
        if (title.isBlank()) return null
        val encodedQ = URLEncoder.encode(title, "UTF-8")
        val json = plexGetJson("$base/search?query=$encodedQ&type=10&X-Plex-Token=$encodedTok") ?: return null
        val meta = json.optJSONObject("MediaContainer")?.optJSONArray("Metadata") ?: return null
        return pickTrack((0 until meta.length()).mapNotNull { meta.optJSONObject(it) }, artist)
    }

    private fun findPlexTrackByMetadata(base: String, encodedTok: String, query: String): JSONObject? {
        val sectionsJson = plexGetJson("$base/library/sections?X-Plex-Token=$encodedTok") ?: return null
        val dirs = sectionsJson.optJSONObject("MediaContainer")?.optJSONArray("Directory") ?: return null
        var musicSectionKey: String? = null
        for (i in 0 until dirs.length()) {
            val d = dirs.optJSONObject(i) ?: continue
            if (d.optString("type") == "artist") {
                musicSectionKey = d.optString("key")
                break
            }
        }
        if (musicSectionKey.isNullOrBlank()) return null

        val tracksJson = plexGetJson(
            "$base/library/sections/$musicSectionKey/all?type=10&sort=random&X-Plex-Container-Start=0&X-Plex-Container-Size=60&X-Plex-Token=$encodedTok"
        ) ?: return null
        val meta = tracksJson.optJSONObject("MediaContainer")?.optJSONArray("Metadata") ?: return null
        if (meta.length() == 0) return null

        val low = query.lowercase()
        val keywords = buildList {
            if (low.contains("джаз") || low.contains("jazz") || low.contains("уют") || low.contains("cozy")) {
                addAll(listOf("jazz", "acoustic", "lounge", "soul", "chill", "blues", "easy"))
            }
            if (low.contains("танц") || low.contains("dance") || low.contains("хит") || low.contains("party")) {
                addAll(listOf("dance", "pop", "disco", "electronic", "club", "upbeat", "party", "funk"))
            }
            if (low.contains("тих") || low.contains("спокой") || low.contains("лаунж") || low.contains("quiet")) {
                addAll(listOf("ambient", "chill", "lounge", "acoustic", "classical", "piano", "calm"))
            }
            if (low.contains("рок") || low.contains("rock")) add("rock")
            if (low.contains("дет") || low.contains("kids")) addAll(listOf("kids", "children", "soundtrack", "disney"))
            if (isEmpty()) add(low)
        }
        val wants90s = low.contains("90")
        val wants80s = low.contains("80")

        val matched = mutableListOf<JSONObject>()
        for (i in 0 until meta.length()) {
            val t = meta.optJSONObject(i) ?: continue
            val year = t.optInt("parentYear", t.optInt("year", 0))
            if (wants90s && year in 1990..1999) {
                matched.add(t)
                continue
            }
            if (wants80s && year in 1980..1989) {
                matched.add(t)
                continue
            }
            val metaBlob = buildString {
                append(t.optString("title", "")).append(' ')
                append(t.optString("grandparentTitle", "")).append(' ')
                append(t.optString("parentTitle", "")).append(' ')
                val genres = t.optJSONArray("Genre")
                if (genres != null) {
                    for (g in 0 until genres.length()) append(genres.optJSONObject(g)?.optString("tag", "")).append(' ')
                }
                val moods = t.optJSONArray("Mood")
                if (moods != null) {
                    for (m in 0 until moods.length()) append(moods.optJSONObject(m)?.optString("tag", "")).append(' ')
                }
            }.lowercase()
            if (keywords.any { kw -> kw.length >= 3 && metaBlob.contains(kw) }) {
                matched.add(t)
            }
        }
        return if (matched.isNotEmpty()) matched.random() else meta.optJSONObject(0)
    }

    private fun plexGetJson(urlStr: String): JSONObject? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return@runCatching null
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()
            JSONObject(body)
        }.getOrNull()
    }

    @Synchronized
    private fun beginPlexRequest(): Int = ++plexRequest

    @Synchronized
    private fun isCurrent(request: Int) = request == plexRequest

    /** Loading takes seconds: by then the music may have been stopped or another track requested. */
    @Synchronized
    private fun startIfStillWanted(player: MediaPlayer, request: Int): Boolean {
        if (request != plexRequest) {
            player.release()
            return false
        }
        releaseCurrentPlayer()
        plexPlayer = player
        player.start()
        return true
    }

    @Synchronized
    private fun releaseIfCurrent(player: MediaPlayer): Boolean {
        if (plexPlayer !== player) return false
        releaseCurrentPlayer()
        return true
    }

    private fun releaseCurrentPlayer() {
        runCatching { plexPlayer?.stop() }
        runCatching { plexPlayer?.release() }
        plexPlayer = null
    }

    @Synchronized
    fun setPlexBackgroundVolume(volume: Float) {
        val v = volume.coerceIn(0.05f, 1f)
        runCatching { plexPlayer?.setVolume(v, v) }
    }

    @Synchronized
    fun stopPlexBackground() {
        plexRequest++ // also cancels a track that is still loading
        releaseCurrentPlayer()
    }

    /**
     * Resolves a guest's free-form song request into a real cloud catalog track
     * (artist, exact title, genre, Apple Music link) via the free iTunes Search API.
     */
    suspend fun searchCloudTrack(query: String): CloudTrackInfo? = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2) return@withContext null
        runCatching {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val url = URL("https://itunes.apple.com/search?term=$encoded&media=music&entity=song&limit=1")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return@runCatching null
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()

            val results = JSONObject(body).optJSONArray("results") ?: return@runCatching null
            if (results.length() == 0) return@runCatching null
            val first = results.getJSONObject(0)
            val track = first.optString("trackName", "").trim()
            val artist = first.optString("artistName", "").trim()
            if (track.isBlank()) return@runCatching null
            CloudTrackInfo(
                trackName = track,
                artistName = artist.ifBlank { "Unknown" },
                genre = first.optString("primaryGenreName", "Music"),
                appleUrl = first.optString("trackViewUrl", "").ifBlank { null }
            )
        }.getOrNull()
    }

    /**
     * Launches playback in the selected cloud music app (YouTube Music / Spotify / Apple Music).
     * Returns true if an external cloud player handled the intent.
     */
    fun playInCloudService(service: CloudMusicService, query: String, track: CloudTrackInfo?): Boolean {
        if (service == CloudMusicService.SKAZ || service == CloudMusicService.NONE) return false
        val searchQuery = track?.displayTitle() ?: query

        // 1) Prefer Android's official MEDIA_PLAY_FROM_SEARCH targeted at the selected cloud app
        val playIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
            putExtra(SearchManager.QUERY, searchQuery)
            if (track != null) {
                putExtra(MediaStore.EXTRA_MEDIA_ARTIST, track.artistName)
                putExtra(MediaStore.EXTRA_MEDIA_TITLE, track.trackName)
            }
            service.packageName?.let { setPackage(it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStartActivity(playIntent)) return true

        // 2) Service-specific web/app deep-link fallback
        val encoded = runCatching { URLEncoder.encode(searchQuery, "UTF-8") }.getOrDefault(searchQuery)
        val fallbackUri = when (service) {
            CloudMusicService.YOUTUBE_MUSIC -> "https://music.youtube.com/search?q=$encoded"
            CloudMusicService.SPOTIFY -> "https://open.spotify.com/search/$encoded"
            CloudMusicService.APPLE_MUSIC -> track?.appleUrl ?: "https://music.apple.com/search?term=$encoded"
            CloudMusicService.NONE, CloudMusicService.SKAZ, CloudMusicService.PLEX -> return false
        }
        val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUri)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return tryStartActivity(viewIntent)
    }

    /**
     * Gently pauses external cloud players (Spotify / YouTube Music / Apple Music)
     * when a toast begins or when the dance time limit expires.
     */
    fun pauseExternalCloudPlayer() = sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)

    /** Continues what [pauseExternalCloudPlayer] interrupted. */
    fun resumeExternalCloudPlayer() = sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)

    private fun sendMediaKey(keyCode: Int) {
        runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
    }

    private fun tryStartActivity(intent: Intent): Boolean {
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    companion object {
        /** «ABBA — Waterloo (Pop)» -> ABBA, Waterloo; a request without an artist is all title. */
        internal fun splitArtistAndTitle(query: String): Pair<String?, String> {
            val parts = query.trim().split(" — ", limit = 2)
            return if (parts.size == 2) parts[0].trim() to parts[1].trim() else null to query.trim()
        }

        /** Plex returns the best match first; a named artist outweighs its order. */
        internal fun pickTrack(found: List<JSONObject>, artist: String?): JSONObject? {
            if (artist == null) return found.firstOrNull()
            return found.firstOrNull { track ->
                listOf("grandparentTitle", "originalTitle").any { field ->
                    val name = track.optString(field)
                    name.isNotBlank() && (name.contains(artist, ignoreCase = true) || artist.contains(name, ignoreCase = true))
                }
            } ?: found.firstOrNull()
        }
    }
}
