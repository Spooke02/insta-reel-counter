package com.akshat.reelscounter

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class ReelDetectorService : AccessibilityService() {

    companion object {
        private const val TAG = "ReelDetector"
    }

    private var lastReelId = ""

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString() ?: return
        if (pkg !in SupportedApps.PACKAGES) return
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED) return
        checkForReel(event.source, pkg)
    }

    private fun checkForReel(source: AccessibilityNodeInfo?, pkg: String) {
        source ?: return
        try {
            val reelId = findContentId(source, pkg, 0) ?: return
            if (reelId == lastReelId) return
            lastReelId = reelId
            CounterStore.increment(applicationContext, pkg)
            val appName = SupportedApps.BY_PKG[pkg]?.label ?: pkg
            Log.d(TAG, "$appName: $reelId")
            sendBroadcast(Intent(OverlayService.ACTION_REEL_DETECTED).apply {
                this.`package` = packageName
                putExtra("pkg", pkg)
            })
        } finally {
            @Suppress("DEPRECATION")
            source.recycle()
        }
    }

    private fun findContentId(node: AccessibilityNodeInfo, pkg: String, depth: Int): String? {
        if (depth > 8) return null
        val desc = node.contentDescription?.toString() ?: ""
        val viewId = node.viewIdResourceName ?: ""

        when (pkg) {
            "com.instagram.android" -> {
                if (desc.startsWith("Reel by ", ignoreCase = true)) return desc
            }
            "com.google.android.youtube" -> {
                // Shorts player: look for reel-related viewIds with content
                if ((viewId.contains("reel") || viewId.contains("shorts")) && desc.length > 3)
                    return "yt:$desc"
                // Channel handle in Shorts feed
                if (desc.startsWith("@") && desc.length in 3..80)
                    return "yt:$desc"
            }
            "com.snapchat.android" -> {
                // Spotlight creator names or video descriptions
                if (desc.length > 5 && !isUiLabel(desc))
                    return "sc:$desc"
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                val id = findContentId(child, pkg, depth + 1)
                if (id != null) return id
            } finally {
                child.recycle()
            }
        }
        return null
    }

    private fun isUiLabel(s: String): Boolean {
        val lower = s.lowercase()
        return lower in setOf(
            "like", "comment", "share", "more", "send", "follow",
            "subscribe", "home", "search", "reels", "shorts",
            "profile", "discover", "spotlight", "stories", "camera",
            "back", "close", "mute", "unmute", "pause", "play"
        )
    }

    override fun onInterrupt() {}
}
