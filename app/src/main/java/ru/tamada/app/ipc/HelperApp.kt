package ru.tamada.app.ipc

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import org.json.JSONException
import org.json.JSONObject
import java.security.MessageDigest

/** The other apps of the same owner that Tamada works with. Anybody can take a package name, but not a signature. */
enum class HelperApp(
    val titleRu: String,
    val packageName: String,
    private val certificate: String,
    private val bridge: String,
    val downloadUrl: String
) {
    SKAZ(
        "Skaz",
        "com.davnozdu.supertonic.tts.fork",
        "62b054520b23feba097ab637e3a9b434dd32f78a0e1999bcbc39569117a7cf3f",
        "com.davnozdu.supertonic.tts.fork.bridge",
        "https://github.com/davnozdu/supertonic-android/releases/latest"
    ),
    RAYA(
        "Рая",
        "com.davnozdu.openvision",
        "576be2d698f6832999fd17a2064aaaaa337461a05f22669855a8f676417f8738",
        "com.davnozdu.openvision.party",
        "https://github.com/davnozdu/raya/releases"
    );

    fun isInstalled(context: Context): Boolean = hasOwnSignature(context, packageName)

    /** The app with this uid is really this one. */
    fun isCaller(context: Context, uid: Int): Boolean =
        packageName in context.packageManager.getPackagesForUid(uid).orEmpty() && hasOwnSignature(context, packageName)

    private fun hasOwnSignature(context: Context, name: String): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val bytes = certificate.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            context.packageManager.hasSigningCertificate(name, bytes, PackageManager.CERT_INPUT_SHA256)
        } else {
            @Suppress("DEPRECATION")
            val signers = context.packageManager.getPackageInfo(name, PackageManager.GET_SIGNATURES).signatures.orEmpty()
            signers.size == 1 && sha256(signers[0].toByteArray()) == certificate
        }
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /**
     * One question over the app's bridge; blocks until it is answered, so never on the main thread.
     * @return null when the app is missing, is of an older version without the bridge, or has died
     */
    fun call(context: Context, method: String, args: JSONObject = JSONObject()): Answer? {
        if (!isInstalled(context)) return null
        return try {
            // With an ordinary (stable) client Android would kill Tamada together with a crashed helper.
            context.contentResolver.acquireUnstableContentProviderClient(Uri.parse("content://$bridge"))?.use { client ->
                client.call(method, args.toString(), null)?.let { Answer(JSONObject(it.getString("json").orEmpty().ifBlank { "{}" }), it) }
            }
        } catch (e: android.os.RemoteException) {
            Log.w(TAG, "$titleRu.$method: ${e.javaClass.simpleName}")
            null
        } catch (e: SecurityException) {
            Log.w(TAG, "$titleRu.$method: ${e.message}")
            null
        } catch (e: JSONException) {
            Log.w(TAG, "$titleRu.$method: ${e.message}")
            null
        }
    }

    class Answer(val json: JSONObject, val extras: Bundle) {
        val isOk get() = json.optBoolean("ok")
        val error: String get() = json.optString("error")
    }

    private companion object {
        const val TAG = "HelperApp"

        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}

/** What the settings say about a helper. */
data class HelperLink(val state: State = State.MISSING, val detailRu: String = "") {
    enum class State { MISSING, CONNECTING, LIMITED, CONNECTED }

    val isInstalled get() = state != State.MISSING
}
