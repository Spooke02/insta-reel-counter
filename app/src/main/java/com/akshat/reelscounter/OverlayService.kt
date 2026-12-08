package com.akshat.reelscounter

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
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
        private const val INSTAGRAM_PKG = "com.instagram.android"
        var isRunning = false
    }

    private lateinit var windowManager: WindowManager
    private lateinit var pillView: TextView
    private val handler = Handler(Looper.getMainLooper())

    private var instagramVisible = false
    private var userHid = false
    private var lastQueryTime = 0L

    // Drag state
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

        registerReceiver(
            receiver,
            IntentFilter(ACTION_REEL_DETECTED),
            RECEIVER_NOT_EXPORTED
        )

        handler.post(pollRunnable)
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacks(pollRunnable)
        setAccessibilityEnabled(false)
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
        try { windowManager.removeView(pillView) } catch (_: Exception) {}
        super.onDestroy()
    }

    // ── Foreground polling ───────────────────────────────────────────────────

    private val pollRunnable = object : Runnable {
        override fun run() {
            val wasForeground = instagramVisible
            isInstagramForeground() // updates instagramVisible
            if (instagramVisible && !wasForeground) {
                userHid = false
                setAccessibilityEnabled(true)
                refreshPill()
                Log.d(TAG, "Instagram opened — accessibility ON")
            } else if (!instagramVisible && wasForeground) {
                setAccessibilityEnabled(false)
                refreshPill()
                Log.d(TAG, "Instagram closed — accessibility OFF")
            }
            handler.postDelayed(this, POLL_INTERVAL)
        }
    }

    private fun isInstagramForeground(): Boolean {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        // Query only since last poll to catch new ACTIVITY_RESUMED events;
        // on first run, look back 5s to pick up the current foreground app.
        val since = if (lastQueryTime == 0L) now - 5_000L else lastQueryTime
        lastQueryTime = now
        val events = usm.queryEvents(since, now)
        val event = UsageEvents.Event()
        var newForeground: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                newForeground = event.packageName
            }
        }
        // Only change state when a new app actually came to foreground
        if (newForeground != null) {
            instagramVisible = newForeground == INSTAGRAM_PKG
        }
        return instagramVisible
    }

    private fun setAccessibilityEnabled(enable: Boolean) {
        try {
            val current = Settings.Secure.getString(
                contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: ""
            val ourService = "$packageName/$packageName.ReelDetectorService"
            val hasOurs = current.contains(ourService)

            if (enable && !hasOurs) {
                val newValue = if (current.isEmpty()) ourService else "$current:$ourService"
                Settings.Secure.putString(
                    contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    newValue
                )
                Settings.Secure.putInt(
                    contentResolver,
                    Settings.Secure.ACCESSIBILITY_ENABLED,
                    1
                )
            } else if (!enable && hasOurs) {
                val newValue = current.split(":")
                    .filter { it != ourService }
                    .joinToString(":")
                Settings.Secure.putString(
                    contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    newValue
                )
                if (newValue.isEmpty()) {
                    Settings.Secure.putInt(
                        contentResolver,
                        Settings.Secure.ACCESSIBILITY_ENABLED,
                        0
                    )
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Can't toggle accessibility — WRITE_SECURE_SETTINGS not granted", e)
        }
    }

    // ── Pill setup ───────────────────────────────────────────────────────────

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
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (!isDragging && (Math.abs(dx) > 10 || Math.abs(dy) > 10)) isDragging = true
                    if (isDragging) {
                        lp.x = initialX + dx.toInt()
                        lp.y = initialY + dy.toInt()
                        windowManager.updateViewLayout(view, lp)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        userHid = true
                        refreshPill()
                    }
                    true
                }
                else -> false
            }
        }
    }

    // ── Pill refresh ─────────────────────────────────────────────────────────

    private val refreshRunnable = Runnable {
        val count = CounterStore.getToday(applicationContext)
        val vis = instagramVisible && !userHid
        pillView.text = "$count"
        pillView.visibility = if (vis) View.VISIBLE else View.GONE
    }

    private fun refreshPill() {
        pillView.removeCallbacks(refreshRunnable)
        pillView.post(refreshRunnable)
    }

    // ── Notification ─────────────────────────────────────────────────────────

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Reels Counter",
            NotificationManager.IMPORTANCE_MIN
        ).apply { description = "Keeps the counter overlay running" }
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification =
        Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Reels Counter")
            .setContentText("Counting your reels…")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build()
}
