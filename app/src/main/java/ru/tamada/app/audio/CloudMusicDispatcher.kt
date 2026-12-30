package ru.tamada.app.audio

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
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
    YOUTUBE_MUSIC("▶️ YouTube Music", "com.google.android.apps.youtube.music"),
    SPOTIFY("🟢 Spotify", "com.spotify.music"),
    APPLE_MUSIC("🍎 Apple Music", "com.apple.android.music")
}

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
            CloudMusicService.SKAZ -> return false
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
