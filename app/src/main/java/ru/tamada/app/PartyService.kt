package ru.tamada.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Keeps the party going while the screen is off or another app is in front: without it Android silences the
 * microphone at once and freezes the host some minutes later. The camera still needs Tamada on the screen.
 */
class PartyService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), types())
        } catch (e: Exception) {
            // The party itself goes on, only without protection from the system.
            Log.w(TAG, "No foreground service: ${e.message}")
            stopSelf()
            return START_NOT_STICKY
        }
        lastStartId = startId
        running = this
        if (!isPartyOn) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tamada:party")
                .apply { acquire(LONGEST_PARTY_MS) }
        }
        // The party lives in the screen's ViewModel: there is nothing to restart after the process dies.
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) = stopSelf()

    override fun onDestroy() {
        if (running === this) running = null
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        super.onDestroy()
    }

    private fun types(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return 0
        val mayListen = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val playback = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        return if (mayListen) playback or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else playback
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Эфир", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Показывается, пока Тамада ведёт вечер"
            }
        )
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_party)
            .setContentTitle("Тамада в эфире")
            .setContentText("Слушает и ведёт вечер. Нажмите, чтобы вернуться.")
            .setContentIntent(open)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val TAG = "PartyService"
        private const val CHANNEL = "party"
        private const val NOTIFICATION_ID = 1
        private const val LONGEST_PARTY_MS = 12 * 60 * 60 * 1000L

        // Both are touched on the main thread only.
        private var isPartyOn = false
        private var running: PartyService? = null

        fun start(context: Context) {
            isPartyOn = true
            runCatching { ContextCompat.startForegroundService(context, Intent(context, PartyService::class.java)) }
                .onFailure { Log.w(TAG, "Not started: ${it.message}") }
        }

        /** Android kills the app if the service is stopped from outside before it has shown its notification. */
        fun stop() {
            isPartyOn = false
            running?.let { it.stopSelf(it.lastStartId) }
        }
    }
}
