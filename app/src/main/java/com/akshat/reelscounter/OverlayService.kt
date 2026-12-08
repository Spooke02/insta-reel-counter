package com.akshat.reelscounter

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.IBinder
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView

class OverlayService : Service() {

    companion object {
        const val ACTION_INSTAGRAM_FOREGROUND = "com.akshat.reelscounter.INSTAGRAM_FOREGROUND"
        const val ACTION_INSTAGRAM_BACKGROUND = "com.akshat.reelscounter.INSTAGRAM_BACKGROUND"
        const val ACTION_REEL_DETECTED = "com.akshat.reelscounter.REEL_DETECTED"
        const val CHANNEL_ID = "reels_overlay"
        private const val TAG = "OverlayService"
        var isRunning = false
    }

    private lateinit var windowManager: WindowManager
    private lateinit var pillView: TextView
    private lateinit var menuView: View

    private var instagramVisible = false
    private var userHid = false

    // Drag state
    private var initialX = 0; private var initialY = 0
    private var initialTouchX = 0f; private var initialTouchY = 0f
    private var isDragging = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            Log.d(TAG, "Broadcast received: ${intent.action}")
            when (intent.action) {
                ACTION_INSTAGRAM_FOREGROUND -> onInstagramOpen()
                ACTION_INSTAGRAM_BACKGROUND -> onInstagramClose()
                ACTION_REEL_DETECTED       -> onReelDetected()
            }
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

        val filter = IntentFilter().apply {
            addAction(ACTION_INSTAGRAM_FOREGROUND)
            addAction(ACTION_INSTAGRAM_BACKGROUND)
            addAction(ACTION_REEL_DETECTED)
        }
        registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)

        // Check if Instagram is already open
        startService(Intent(this, AppWatcherService::class.java))
    }

    override fun onDestroy() {
        isRunning = false
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
        try { windowManager.removeView(pillView) } catch (_: Exception) {}
        super.onDestroy()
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

    // ── State changes ────────────────────────────────────────────────────────

    private fun onInstagramOpen() {
        Log.d(TAG, "Instagram OPEN — showing pill")
        instagramVisible = true
        userHid = false
        refreshPill()
    }

    private fun onInstagramClose() {
        instagramVisible = false
        dismissMenu()
        // Always go through refreshPill() — do NOT set visibility directly here.
        // Setting it directly creates a race: if FOREGROUND and BACKGROUND arrive in
        // the same millisecond burst (Instagram fires multiple window events on open),
        // both queue a .post{}, and the last one wins by accident. With refreshPill()
        // as the only path, the .post{} closure reads instagramVisible at execution
        // time, so whatever state is true *when the UI thread runs* is what shows.
        refreshPill()
    }

    private fun onReelDetected() {
        refreshPill()
    }

    private val refreshRunnable = Runnable {
        val count = CounterStore.getToday(applicationContext)
        val vis = instagramVisible && !userHid
        Log.d(TAG, "refreshPill: count=$count igVisible=$instagramVisible userHid=$userHid → ${if (vis) "VISIBLE" else "GONE"}")
        pillView.text = "$count"
        pillView.visibility = if (vis) View.VISIBLE else View.GONE
    }

    private fun refreshPill() {
        pillView.removeCallbacks(refreshRunnable)
        pillView.post(refreshRunnable)
    }

    private fun dismissMenu() {
        // placeholder for future context menu dismissal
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

    private fun buildNotification(): Notification {
        val pauseIntent = PendingIntent.getBroadcast(
            this, 0,
            Intent(ReelDetectorService.ACTION_PAUSE).apply { `package` = packageName },
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Reels Counter")
            .setContentText("Counting your reels…")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .addAction(Notification.Action.Builder(
                null, "Pause (for banking apps)", pauseIntent
            ).build())
            .build()
    }
}
