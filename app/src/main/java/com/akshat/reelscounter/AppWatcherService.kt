package com.akshat.reelscounter

import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.IBinder

/**
 * One-shot startup service.
 * Checks if Instagram is currently in the foreground using UsageEvents (60s window).
 * If yes, fires ACTION_INSTAGRAM_FOREGROUND so OverlayService shows the pill.
 * Then immediately stops itself.
 */
class AppWatcherService : Service() {

    companion object {
        var isRunning = false
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        if (isInstagramForeground()) {
            sendBroadcast(Intent(OverlayService.ACTION_INSTAGRAM_FOREGROUND).apply {
                `package` = packageName
            })
        }
        stopSelf()
    }

    override fun onDestroy() {
        isRunning = false
        super.onDestroy()
    }

    private fun isInstagramForeground(): Boolean {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val usageEvents = usm.queryEvents(now - 60_000L, now)
        val event = UsageEvents.Event()
        var lastForegroundPkg: String? = null
        while (usageEvents.hasNextEvent()) {
            usageEvents.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                lastForegroundPkg = event.packageName
            }
        }
        return lastForegroundPkg == "com.instagram.android"
    }
}
