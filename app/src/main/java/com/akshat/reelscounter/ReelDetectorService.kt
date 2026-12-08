package com.akshat.reelscounter

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Only counts reels via scroll events. Foreground/background detection
 * is handled by OverlayService via UsageStatsManager, which also toggles
 * this service on/off so banking apps never see it enabled.
 */
class ReelDetectorService : AccessibilityService() {

    companion object {
        private const val TAG = "ReelDetector"
        private const val INSTAGRAM_PKG = "com.instagram.android"
    }

    private var lastReelId = ""

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        if (event.packageName?.toString() != INSTAGRAM_PKG) return
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED) return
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

    override fun onInterrupt() {}
}
