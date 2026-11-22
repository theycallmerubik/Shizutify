package ir.ru_bic.shizutify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

class ShizutifyKeepAliveService : Service() {

    companion object {
        private const val CHANNEL_ID = "shizutify_service_status"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_START = "ir.ru_bic.shizutify.action.START_KEEP_ALIVE"
        const val ACTION_PAUSE_FROM_NOTIFICATION = "ir.ru_bic.shizutify.action.PAUSE_SERVICE"
        const val ACTION_SERVICE_STATE_CHANGED = "ir.ru_bic.shizutify.action.STATE_CHANGED"

        fun start(context: Context) {
            val intent = Intent(context, ShizutifyKeepAliveService::class.java).apply {
                action = ACTION_START
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                // On Android 12-16, starting FGS from background may throw ForegroundServiceStartNotAllowedException
                DebugLogger.log("FGS", "Could not start KeepAliveService: ${e.message}")
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, ShizutifyKeepAliveService::class.java))
            } catch (e: Exception) {
                DebugLogger.log("FGS", "Could not stop KeepAliveService: ${e.message}")
            }
        }
    }

    private lateinit var prefs: PrefsManager

    override fun onCreate() {
        super.onCreate()
        prefs = PrefsManager(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE_FROM_NOTIFICATION -> {
                DebugLogger.log("FGS", "Pause tapped from status notification")
                prefs.isServiceEnabled = false
                ListenerWatchdogWorker.cancel(this)

                // Tell MainActivity (if open) to update its UI immediately
                val stateIntent = Intent(ACTION_SERVICE_STATE_CHANGED).apply {
                    setPackage(packageName)
                }
                sendBroadcast(stateIntent)

                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            else -> {
                if (!prefs.isServiceEnabled) {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }

                val notification = buildStatusNotification()
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                } else {
                    0
                }

                try {
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
                    DebugLogger.log("FGS", "KeepAliveService started in foreground")
                } catch (e: Exception) {
                    DebugLogger.log("ERROR", "startForeground failed: ${e.message}")
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        DebugLogger.log("FGS", "KeepAliveService destroyed")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Service Status",
            NotificationManager.IMPORTANCE_LOW // Silent: no sound, no heads-up popup
        ).apply {
            description = "Shows when Shizutify is actively monitoring for ads"
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            setSound(null, null)
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(channel)
    }

    private fun buildStatusNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseIntent = Intent(this, ShizutifyKeepAliveService::class.java).apply {
            action = ACTION_PAUSE_FROM_NOTIFICATION
        }
        val pausePendingIntent = PendingIntent.getService(
            this,
            1,
            pauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusText = "Shizutify is running"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Shizutify")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openAppPendingIntent)
            .addAction(
                R.drawable.ic_pause_rounded,
                "Pause",
                pausePendingIntent
            )
            .build()
    }
}