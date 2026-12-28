package ir.ru_bic.shizutify

import android.Manifest
import android.animation.ArgbEvaluator
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import ir.ru_bic.shizutify.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PrefsManager

    private var currentVisualState: Int? = null
    private var pulseAnimator: ObjectAnimator? = null

    companion object {
        private const val STATE_PERMISSION_NEEDED = 0
        private const val STATE_PAUSED = 1
        private const val STATE_RUNNING = 2
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        DebugLogger.log("UI", "POST_NOTIFICATIONS permission granted=$granted")
        if (prefs.isServiceEnabled) {
            ShizutifyKeepAliveService.start(this)
        }
    }

    private val shizukuPermissionListener =
        Shizuku.OnRequestPermissionResultListener { _, _ ->
            updateStatusUi(animate = true)
        }

    private val serviceStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ShizutifyKeepAliveService.ACTION_SERVICE_STATE_CHANGED) {
                updateStatusUi(animate = true)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applySystemBarInsets(binding.rootMain)

        prefs = PrefsManager(this)
        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)

        ContextCompat.registerReceiver(
            this,
            serviceStateReceiver,
            IntentFilter(ShizutifyKeepAliveService.ACTION_SERVICE_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        setupButtons()
        updateStatusUi(animate = false)
    }

    override fun onResume() {
        super.onResume()
        ensureListenerRebound()
        syncBackgroundKeepAlive()
        updateStatusUi(animate = true)
    }

    override fun onDestroy() {
        super.onDestroy()
        pulseAnimator?.cancel()
        try {
            unregisterReceiver(serviceStateReceiver)
        } catch (_: Exception) {
        }
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupButtons() {
        binding.btnInfo.setOnClickListener {
            startActivity(Intent(this, MoreInfoActivity::class.java))
        }

        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        binding.btnToggleService.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pulseAnimator?.pause()
                    v.animate()
                        .scaleX(0.92f)
                        .scaleY(0.92f)
                        .setDuration(120)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate()
                        .scaleX(1.0f)
                        .scaleY(1.0f)
                        .setDuration(320)
                        .setInterpolator(OvershootInterpolator(2.2f))
                        .withEndAction {
                            if (currentVisualState == STATE_RUNNING) {
                                pulseAnimator?.resume()
                            }
                        }
                        .start()
                }
            }
            false
        }

        binding.btnToggleService.setOnClickListener { view ->
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)

            if (!isNotificationListenerEnabled()) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                return@setOnClickListener
            }

            if (!ShizukuShell.isAvailableAndGranted()) {
                requestShizukuPermission()
                return@setOnClickListener
            }

            if (!isIgnoringBatteryOptimizations()) {
                openBatteryOptimizationSettings()
                return@setOnClickListener
            }

            val enable = !prefs.isServiceEnabled
            prefs.isServiceEnabled = enable
            DebugLogger.log("UI", "Service toggled -> enabled=$enable")

            if (enable) {
                requestPostNotificationsIfNeeded()
                ShizutifyKeepAliveService.start(this)
                ListenerWatchdogWorker.schedule(this)
                ensureListenerRebound()
                lifecycleScope.launch(Dispatchers.IO) {
                    ShizukuShell.applyBackgroundWhitelist(packageName)
                }
            } else {
                ShizutifyKeepAliveService.stop(this)
                ListenerWatchdogWorker.cancel(this)
            }

            updateStatusUi(animate = true)
        }

        binding.cardAlertBanner.setOnClickListener {
            when {
                !isNotificationListenerEnabled() -> {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
                !ShizukuShell.isAvailableAndGranted() -> {
                    requestShizukuPermission()
                }
                !isIgnoringBatteryOptimizations() -> {
                    openBatteryOptimizationSettings()
                }
            }
        }
    }

    private fun requestPostNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun syncBackgroundKeepAlive() {
        val ready = isNotificationListenerEnabled() && ShizukuShell.isAvailableAndGranted()
        if (prefs.isServiceEnabled && ready) {
            ShizutifyKeepAliveService.start(this)
            ListenerWatchdogWorker.schedule(this)
        } else {
            ShizutifyKeepAliveService.stop(this)
            ListenerWatchdogWorker.cancel(this)
        }
    }

    private fun ensureListenerRebound() {
        if (!isNotificationListenerEnabled()) return
        if (!AdSkipNotificationService.isListenerConnected) {
            DebugLogger.log("SERVICE", "Listener unbound on resume - forcing component toggle rebind")
            ListenerWatchdogWorker.forceRebindListener(this)
        }
    }

    private fun updateStatusUi(animate: Boolean) {
        val notifOk = isNotificationListenerEnabled()
        val shizukuOk = ShizukuShell.isAvailableAndGranted()
        val batteryOk = isIgnoringBatteryOptimizations()

        if (!notifOk || !shizukuOk) {
            prefs.isServiceEnabled = false
            ShizutifyKeepAliveService.stop(this)
            ListenerWatchdogWorker.cancel(this)
        }

        val isRunning = prefs.isServiceEnabled && notifOk && shizukuOk

        when {
            !notifOk -> showAlertBanner(getString(R.string.alert_notif_permission))
            !shizukuOk -> showAlertBanner(getString(R.string.alert_shizuku_permission))
            !batteryOk -> showAlertBanner(getString(R.string.alert_battery_saver))
            else -> hideAlertBanner()
        }

        val newState = when {
            !notifOk || !shizukuOk || !batteryOk -> STATE_PERMISSION_NEEDED
            isRunning -> STATE_RUNNING
            else -> STATE_PAUSED
        }

        val targetButtonColor = ContextCompat.getColor(
            this,
            if (newState == STATE_PAUSED) R.color.paused_slate else R.color.primary_terracotta
        )
        val targetBadgeColor = ContextCompat.getColor(
            this,
            if (newState == STATE_RUNNING) R.color.status_running_sage else R.color.status_paused_sage
        )
        val targetIconRes =
            if (newState == STATE_PAUSED) R.drawable.ic_pause_rounded else R.drawable.ic_play_rounded
        val targetStatusText =
            getString(if (newState == STATE_RUNNING) R.string.status_running else R.string.status_paused)

        if (currentVisualState != newState) {
            val shouldAnimate = animate && currentVisualState != null
            currentVisualState = newState

            if (shouldAnimate) {
                animateCardColor(binding.btnToggleService, targetButtonColor)
                animateCardColor(binding.cardStatusBadge, targetBadgeColor)
                animateIconSwap(targetIconRes)
                animateStatusText(targetStatusText)
            } else {
                binding.btnToggleService.setCardBackgroundColor(targetButtonColor)
                binding.cardStatusBadge.setCardBackgroundColor(targetBadgeColor)
                binding.ivToggleIcon.setImageResource(targetIconRes)
                binding.tvStatusBadge.text = targetStatusText
            }

            updateBreathingPulse(enable = (newState == STATE_RUNNING))
        }
    }

    private fun animateCardColor(card: MaterialCardView, @ColorInt toColor: Int) {
        val fromColor = card.cardBackgroundColor.defaultColor
        if (fromColor == toColor) return

        ValueAnimator.ofObject(ArgbEvaluator(), fromColor, toColor).apply {
            duration = 350
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                card.setCardBackgroundColor(animator.animatedValue as Int)
            }
            start()
        }
    }

    private fun animateIconSwap(@DrawableRes newIconRes: Int) {
        binding.ivToggleIcon.animate()
            .scaleX(0.35f)
            .scaleY(0.35f)
            .rotationBy(75f)
            .alpha(0f)
            .setDuration(140)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                binding.ivToggleIcon.setImageResource(newIconRes)
                binding.ivToggleIcon.rotation = -75f
                binding.ivToggleIcon.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .rotation(0f)
                    .alpha(1f)
                    .setDuration(280)
                    .setInterpolator(OvershootInterpolator(1.8f))
                    .start()
            }
            .start()
    }

    private fun animateStatusText(newText: String) {
        if (binding.tvStatusBadge.text == newText) return
        binding.tvStatusBadge.animate()
            .alpha(0f)
            .translationY(10f)
            .setDuration(130)
            .withEndAction {
                binding.tvStatusBadge.text = newText
                binding.tvStatusBadge.translationY = -10f
                binding.tvStatusBadge.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(200)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            }
            .start()
    }

    private fun updateBreathingPulse(enable: Boolean) {
        pulseAnimator?.cancel()
        if (enable) {
            val scaleX = PropertyValuesHolder.ofFloat(View.SCALE_X, 1.0f, 1.035f)
            val scaleY = PropertyValuesHolder.ofFloat(View.SCALE_Y, 1.0f, 1.035f)
            pulseAnimator = ObjectAnimator.ofPropertyValuesHolder(
                binding.btnToggleService,
                scaleX,
                scaleY
            ).apply {
                duration = 1600
                repeatCount = ObjectAnimator.INFINITE
                repeatMode = ObjectAnimator.REVERSE
                interpolator = AccelerateDecelerateInterpolator()
                start()
            }
        } else {
            binding.btnToggleService.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(200)
                .start()
        }
    }

    private fun showAlertBanner(message: String) {
        binding.tvAlertBanner.text = message
        if (binding.cardAlertBanner.visibility != View.VISIBLE) {
            binding.cardAlertBanner.alpha = 0f
            binding.cardAlertBanner.translationY = 24f
            binding.cardAlertBanner.visibility = View.VISIBLE
            binding.cardAlertBanner.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(250)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    private fun hideAlertBanner() {
        if (binding.cardAlertBanner.visibility == View.VISIBLE) {
            binding.cardAlertBanner.animate()
                .alpha(0f)
                .translationY(24f)
                .setDuration(200)
                .withEndAction {
                    binding.cardAlertBanner.visibility = View.GONE
                }
                .start()
        }
    }

    private fun isShizukuInstalled(): Boolean {
        return try {
            packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            DebugLogger.log("ERROR", "Failed to open URL $url: ${e.message}")
        }
    }

    private fun requestShizukuPermission() {
        try {
            if (Shizuku.pingBinder()) {
                Shizuku.requestPermission(1001)
                return
            }

            if (!isShizukuInstalled()) {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Shizuku Not Installed")
                    .setMessage(
                        "Shizutify requires Shizuku to skip ads without root. " +
                                "Install Shizuku-Next (recommended) or the official Shizuku release from GitHub, then start its service."
                    )
                    .setPositiveButton("Shizuku-Next (Recommended)") { _, _ ->
                        openUrl("https://github.com/rushiranpise/Shizuku-Next/releases/latest")
                    }
                    .setNegativeButton("Official Shizuku") { _, _ ->
                        openUrl("https://github.com/RikkaApps/Shizuku/releases/latest")
                    }
                    .setNeutralButton("Cancel", null)
                    .show()
            } else {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Shizuku Not Running")
                    .setMessage("Please open the Shizuku app and start the Shizuku service first.")
                    .setPositiveButton("Open Shizuku") { _, _ ->
                        packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let {
                            startActivity(it)
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        } catch (e: Exception) {
            DebugLogger.log("ERROR", "Shizuku permission check failed: ${e.message}")
        }
    }

    private fun isNotificationListenerEnabled(): Boolean {
        val cn = ComponentName(this, AdSkipNotificationService::class.java)
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return flat != null && flat.contains(cn.flattenToString())
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    @SuppressLint("BatteryLife")
    private fun openBatteryOptimizationSettings() {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (ex: Exception) {
                val appDetailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(appDetailsIntent)
            }
        }
    }

    private fun applySystemBarInsets(view: View) {
        val initialLeft = view.paddingLeft
        val initialTop = view.paddingTop
        val initialRight = view.paddingRight
        val initialBottom = view.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(
                initialLeft + bars.left,
                initialTop + bars.top,
                initialRight + bars.right,
                initialBottom + bars.bottom
            )
            insets
        }
    }
}