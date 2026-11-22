package ir.ru_bic.shizutify

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class ListenerWatchdogWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        private const val WORK_NAME = "ShizutifyListenerWatchdog"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ListenerWatchdogWorker>(
                1, TimeUnit.HOURS
            ).build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
            DebugLogger.log("WATCHDOG", "Scheduled hourly auto-rebind watchdog")
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
            DebugLogger.log("WATCHDOG", "Cancelled auto-rebind watchdog")
        }

        fun forceRebindListener(context: Context) {
            val componentName = ComponentName(context, AdSkipNotificationService::class.java)
            val pm = context.packageManager
            try {
                pm.setComponentEnabledSetting(
                    componentName,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
                pm.setComponentEnabledSetting(
                    componentName,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
                NotificationListenerService.requestRebind(componentName)
                DebugLogger.log("WATCHDOG", "Forced PackageManager toggle + requestRebind()")
            } catch (e: Exception) {
                DebugLogger.log("ERROR", "forceRebindListener failed: ${e.message}")
            }
        }
    }

    override suspend fun doWork(): Result {
        val prefs = PrefsManager(applicationContext)
        if (!prefs.isServiceEnabled) {
            return Result.success()
        }

        val cn = ComponentName(applicationContext, AdSkipNotificationService::class.java)
        val flat = Settings.Secure.getString(
            applicationContext.contentResolver,
            "enabled_notification_listeners"
        )
        val hasNotifPerm = flat != null && flat.contains(cn.flattenToString())

        if (!hasNotifPerm) {
            DebugLogger.log("WATCHDOG", "Notification access missing; skipping rebind")
            return Result.success()
        }

        // Re-apply Shizuku whitelist in case HyperOS reset it overnight
        ShizukuShell.applyBackgroundWhitelist(applicationContext.packageName)

        // If Android dropped the NotificationListenerService binder, force a fresh bind
        if (!AdSkipNotificationService.isListenerConnected) {
            DebugLogger.log("WATCHDOG", "Detected Listener Bound = false in background; rebinding...")
            forceRebindListener(applicationContext)
        } else {
            DebugLogger.log("WATCHDOG", "Health check OK (Listener Bound = true)")
        }

        return Result.success()
    }
}