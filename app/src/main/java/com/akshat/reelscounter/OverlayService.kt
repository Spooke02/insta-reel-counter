package com.akshat.reelscounter

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView

class OverlayService : Service() {

    companion object {
        const val ACTION_REEL_DETECTED = "com.akshat.reelscounter.REEL_DETECTED"
        const val CHANNEL_ID = "reels_overlay"
        private const val TAG = "OverlayService"
        private const val POLL_INTERVAL = 1000L
        var isRunning = false
    }

    private lateinit var windowManager: WindowManager
    private lateinit var pillView: TextView
    private val handler = Handler(Looper.getMainLooper())

    private var currentAppPkg: String? = null // which supported app is foreground
    private var userHid = false
    private var lastQueryTime = 0L
    private var canAutoToggle = false

    private var initialX = 0; private var initialY = 0
    private var initialTouchX = 0f; private var initialTouchY = 0f
    private var isDragging = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == ACTION_REEL_DETECTED) refreshPill()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannel()
        startForeground(1, buildNotification())

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        setupPill()

        canAutoToggle = hasWriteSecureSettings()
        registerReceiver(receiver, IntentFilter(ACTION_REEL_DETECTED), RECEIVER_NOT_EXPORTED)
        handler.post(pollRunnable)
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacks(pollRunnable)
        if (canAutoToggle) setAccessibilityEnabled(false)
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
        try { windowManager.removeView(pillView) } catch (_: Exception) {}
        super.onDestroy()
    }

    // ── Foreground polling ───────────────────────────────────────────────────

    private val pollRunnable = object : Runnable {
        override fun run() {
            val wasPkg = currentAppPkg
            pollForeground()
            val nowPkg = currentAppPkg

            if (nowPkg != null && wasPkg == null) {
                userHid = false
                if (canAutoToggle) setAccessibilityEnabled(true)
                refreshPill()
                Log.i(TAG, "${SupportedApps.BY_PKG[nowPkg]?.label} opened")
            } else if (nowPkg == null && wasPkg != null) {
                if (canAutoToggle) setAccessibilityEnabled(false)
                refreshPill()
                Log.i(TAG, "${SupportedApps.BY_PKG[wasPkg]?.label} closed")
            } else if (nowPkg != null && nowPkg != wasPkg) {
                // Switched between supported apps
                userHid = false
                refreshPill()
                Log.i(TAG, "Switched to ${SupportedApps.BY_PKG[nowPkg]?.label}")
            }

            // Track time spent in supported app
            if (nowPkg != null) {
                CounterStore.addTime(applicationContext, nowPkg, (POLL_INTERVAL / 1000).toInt())
            }

            handler.postDelayed(this, POLL_INTERVAL)
        }
    }

    private fun pollForeground() {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val since = if (lastQueryTime == 0L) now - 5_000L else lastQueryTime
        lastQueryTime = now
        val events = usm.queryEvents(since, now)
        val event = UsageEvents.Event()
        var newForeground: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
                && event.packageName != packageName) {
                newForeground = event.packageName
            }
        }
        if (newForeground != null) {
            currentAppPkg = if (newForeground in SupportedApps.PACKAGES) newForeground else null
        }
    }

    private fun setAccessibilityEnabled(enable: Boolean) {
        try {
            val current = Settings.Secure.getString(
                contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: ""
            val ourService = "$packageName/$packageName.ReelDetectorService"
            val hasOurs = current.contains(ourService)

            if (enable && !hasOurs) {
                val newValue = if (current.isEmpty()) ourService else "$current:$ourService"
                Settings.Secure.putString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, newValue)
                Settings.Secure.putInt(contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            } else if (!enable && hasOurs) {
                val newValue = current.split(":").filter { it != ourService }.joinToString(":")
                Settings.Secure.putString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, newValue)
                if (newValue.isEmpty()) {
                    Settings.Secure.putInt(contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Can't toggle accessibility — WRITE_SECURE_SETTINGS not granted", e)
        }
    }

    private fun hasWriteSecureSettings(): Boolean {
        return try {
            val current = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
            Settings.Secure.putString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, current)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    // ── Pill ─────────────────────────────────────────────────────────────────

    private fun setupPill() {
        pillView = TextView(this).apply {
            text = "0"
            textSize = 14f
            setPadding(24, 10, 24, 10)
            setBackgroundResource(R.drawable.pill_bg)
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            visibility = View.GONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 0
        }

        windowManager.addView(pillView, params)

        pillView.setOnTouchListener { view, event ->
            val lp = view.layoutParams as WindowManager.LayoutParams
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = lp.x; initialY = lp.y
                    initialTouchX = event.rawX; initialTouchY = event.rawY
                    isDragging = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (!isDragging && (Math.abs(dx) > 10 || Math.abs(dy) > 10)) isDragging = true
                    if (isDragging) {
                        lp.x = initialX + dx.toInt(); lp.y = initialY + dy.toInt()
                        windowManager.updateViewLayout(view, lp)
                    }; true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) { userHid = true; refreshPill() }; true
                }
                else -> false
            }
        }
    }

    private val refreshRunnable = Runnable {
        val pkg = currentAppPkg
        val count = if (pkg != null) CounterStore.getToday(applicationContext, pkg) else 0
        val vis = currentAppPkg != null && !userHid
        pillView.text = "$count"
        pillView.visibility = if (vis) View.VISIBLE else View.GONE
    }

    private fun refreshPill() {
        pillView.removeCallbacks(refreshRunnable)
        pillView.post(refreshRunnable)
    }

    // ── Notification ─────────────────────────────────────────────────────────

    private fun createNotificationChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Reels Counter", NotificationManager.IMPORTANCE_MIN)
            .apply { description = "Keeps the counter overlay running" }
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Reels Counter")
            .setContentText("Tracking short videos")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentIntent(pi)
            .build()
    }
}
