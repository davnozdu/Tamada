package ru.tamada.app.audio

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.provider.MediaStore
import android.view.KeyEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

enum class CloudMusicService(
    val labelRu: String,
    val packageName: String?
) {
    SKAZ("🎵 Skaz (фон)", null),
    PLEX("🟠 Plex (фон)", "com.plexapp.android"),
    YOUTUBE_MUSIC("▶️ YouTube Music", "com.google.android.apps.youtube.music"),
    SPOTIFY("🟢 Spotify", "com.spotify.music"),
    APPLE_MUSIC("🍎 Apple Music", "com.apple.android.music")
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
    val errorMessage: String? = null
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
     * Searches the user's personal Plex Media Server for a matching audio track (type=10)
     * and streams it 100% in the background via Android MediaPlayer (zero screen activation!).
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
        runCatching {
            val encodedQ = URLEncoder.encode(query.trim(), "UTF-8")
            val encodedTok = URLEncoder.encode(tok, "UTF-8")
            val searchUrl = URL("$base/search?query=$encodedQ&type=10&X-Plex-Token=$encodedTok")
            val conn = (searchUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) {
                val code = conn.responseCode
                conn.disconnect()
                return@runCatching PlexPlayResult(false, errorMessage = "Plex HTTP $code")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()

            val metadata = JSONObject(body)
                .optJSONObject("MediaContainer")
                ?.optJSONArray("Metadata")
            if (metadata == null || metadata.length() == 0) {
                return@runCatching PlexPlayResult(false, errorMessage = "Трек «$query» не найден в вашей библиотеке Plex")
            }
            val trackObj = metadata.getJSONObject(0)
            val title = trackObj.optString("title", query)
            val artist = trackObj.optString("grandparentTitle", "").ifBlank {
                trackObj.optString("originalTitle", "")
            }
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
            stopPlexBackground()
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(streamUrl)
                setVolume(volume.coerceIn(0.05f, 1f), volume.coerceIn(0.05f, 1f))
                prepare()
                start()
            }
            plexPlayer = mp
            val fullTitle = if (artist.isNotBlank()) "$artist — $title" else title
            PlexPlayResult(started = true, trackTitle = fullTitle)
        }.getOrElse { e ->
            PlexPlayResult(false, errorMessage = e.message ?: "Ошибка воспроизведения Plex")
        }
    }

    fun setPlexBackgroundVolume(volume: Float) {
        val v = volume.coerceIn(0.05f, 1f)
        runCatching { plexPlayer?.setVolume(v, v) }
    }

    fun stopPlexBackground() {
        runCatching {
            plexPlayer?.stop()
            plexPlayer?.release()
        }
        plexPlayer = null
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
        if (service == CloudMusicService.SKAZ) return false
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
            CloudMusicService.SKAZ, CloudMusicService.PLEX -> return false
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
    fun pauseExternalCloudPlayer() {
        runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
        }
    }

    private fun tryStartActivity(intent: Intent): Boolean {
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
