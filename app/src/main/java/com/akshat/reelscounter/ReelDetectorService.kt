package com.akshat.reelscounter

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Sole authority for show/hide events.
 * - TYPE_WINDOW_STATE_CHANGED from non-Instagram packages → BACKGROUND broadcast
 * - TYPE_WINDOW_STATE_CHANGED from Instagram → FOREGROUND broadcast + reel check
 * - TYPE_VIEW_SCROLLED in Instagram → reel detection via node tree walk
 */
class ReelDetectorService : AccessibilityService() {

    companion object {
        const val INSTAGRAM_PKG = "com.instagram.android"
        const val ACTION_PAUSE = "com.akshat.reelscounter.PAUSE_DETECTOR"
        private const val TAG = "ReelDetector"
    }

    private var instagramWasActive = false
    private var lastReelId = ""

    private val pauseReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            Log.d(TAG, "Pause requested — calling disableSelf()")
            disableSelf()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        registerReceiver(pauseReceiver, IntentFilter(ACTION_PAUSE), RECEIVER_NOT_EXPORTED)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString()

        // Window changed to something other than Instagram
        // Ignore our own package (overlay pill fires window events) and system packages
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            && pkg != INSTAGRAM_PKG
            && !pkg.isNullOrEmpty()
            && pkg != "android"
            && pkg != "com.android.systemui"
            && pkg != packageName) {
            if (instagramWasActive) {
                Log.d(TAG, "Instagram BACKGROUND: pkg=$pkg class=${event.className}")
                instagramWasActive = false
                sendBroadcast(Intent(OverlayService.ACTION_INSTAGRAM_BACKGROUND).apply {
                    `package` = packageName
                })
            }
            return
        }

        if (pkg != INSTAGRAM_PKG) return

        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_SCROLLED        -> handleScroll(event)
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> handleWindowState(event)
        }
    }

    private fun handleWindowState(event: AccessibilityEvent) {
        instagramWasActive = true
        Log.d(TAG, "Instagram FOREGROUND: ${event.className}")
        sendBroadcast(Intent(OverlayService.ACTION_INSTAGRAM_FOREGROUND).apply {
            `package` = packageName
        })
    }

    private fun handleScroll(event: AccessibilityEvent) {
        if (!instagramWasActive) return
        checkForReel(event.source)
    }

    private fun checkForReel(source: AccessibilityNodeInfo?) {
        source ?: return
        try {
            val reelId = findReelId(source, depth = 0) ?: return
            if (reelId == lastReelId) return
            lastReelId = reelId
            val count = CounterStore.getToday(applicationContext) + 1
            Log.d(TAG, "New reel: $reelId → count=$count")
            CounterStore.increment(applicationContext)
            sendBroadcast(Intent(OverlayService.ACTION_REEL_DETECTED).apply {
                `package` = packageName
            })
        } finally {
            @Suppress("DEPRECATION")
            source.recycle()
        }
    }

    // Returns a stable ID for the current reel, or null if not on a reel
    private fun findReelId(node: AccessibilityNodeInfo, depth: Int): String? {
        if (depth > 5) return null
        val desc = node.contentDescription?.toString() ?: ""
        if (desc.startsWith("Reel by ", ignoreCase = true)) return desc
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                val id = findReelId(child, depth + 1)
                if (id != null) return id
            } finally {
                child.recycle()
            }
        }
        return null
    }

    override fun onInterrupt() {
        // Phone call or dialog — do NOT send BACKGROUND here.
    }

    override fun onDestroy() {
        try { unregisterReceiver(pauseReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }
}
