package ru.tamada.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import ru.tamada.app.BuildConfig
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String?,
    val htmlUrl: String
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

enum class InstallStep { INSTALLER_OPENED, PERMISSION_REQUESTED }

/**
 * Self-contained GitHub Releases auto-updater for Tamada APK.
 * Checks https://api.github.com/repos/davnozdu/Tamada/releases/latest,
 * downloads the signed release APK into cacheDir/updates/, and triggers Android installer.
 * Because builds use a permanent signing key (tamada-release.jks), updates install cleanly
 * in-place without losing settings or guest history.
 */
class AppUpdater(
    private val context: Context,
    private val repoOwner: String = "davnozdu",
    private val repoName: String = "Tamada"
) {

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val apiUrl = "https://api.github.com/repos/$repoOwner/$repoName/releases/latest"
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Tamada-Android/${BuildConfig.VERSION_NAME}")
            }

            val code = conn.responseCode
            if (code == 404) {
                return@withContext UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
            }
            if (code !in 200..299) {
                return@withContext UpdateCheckResult.Error("GitHub HTTP $code")
            }

            val raw = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val json = JSONObject(raw)
            val tag = json.optString("tag_name", "").trim()
            val cleanRemote = tag.removePrefix("v").removePrefix("V")
            val notes = json.optString("body", "").trim()
            val htmlUrl = json.optString("html_url", "https://github.com/$repoOwner/$repoName/releases")

            val assets = json.optJSONArray("assets")
            var apkUrl: String? = null
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = asset.optString("browser_download_url", "").ifBlank { null }
                        break
                    }
                }
            }

            if (isNewerVersion(cleanRemote, BuildConfig.VERSION_NAME)) {
                UpdateCheckResult.UpdateAvailable(
                    ReleaseInfo(
                        tagName = tag,
                        versionName = cleanRemote,
                        releaseNotes = notes,
                        apkDownloadUrl = apkUrl,
                        htmlUrl = htmlUrl
                    )
                )
            } else {
                UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(e.message ?: "Ошибка проверки обновлений")
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun downloadAndInstall(
        apkUrl: String,
        onProgress: (Int) -> Unit = {}
    ): Result<InstallStep> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(updatesDir, "tamada-update.apk")

            conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 12_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "Tamada-Android/${BuildConfig.VERSION_NAME}")
            }

            val code = conn.responseCode
            if (code !in 200..299) error("GitHub HTTP $code")
            val totalBytes = conn.contentLengthLong
            var downloaded = 0L
            conn.inputStream.use { input ->
                FileOutputStream(apkFile).use { output ->
                    val buffer = ByteArray(8192)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (totalBytes > 0) {
                            onProgress(((downloaded * 100) / totalBytes).toInt().coerceIn(0, 100))
                        }
                    }
                }
            }

            if (totalBytes > 0 && downloaded != totalBytes) error("файл скачан не полностью, попробуйте ещё раз")

            Result.success(withContext(Dispatchers.Main) { launchInstaller(apkFile) })
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun launchInstaller(apkFile: File): InstallStep {
        if (!context.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settingsIntent)
            return InstallStep.PERMISSION_REQUESTED
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return InstallStep.INSTALLER_OPENED
    }

    private fun isNewerVersion(remote: String, local: String): Boolean {
        if (remote.isBlank()) return false
        val remoteParts = remote.substringBefore("-").split(".").mapNotNull { it.toIntOrNull() }
        val localParts = local.substringBefore("-").split(".").mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(remoteParts.size, localParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val l = localParts.getOrElse(i) { 0 }
            if (r != l) return r > l
        }
        return false
    }
}
