package com.akshat.reelscounter

import android.app.Service
import android.content.Intent
import android.os.IBinder

/**
 * Legacy one-shot service, kept for manifest compatibility.
 * OverlayService now handles foreground detection via polling.
 */
class AppWatcherService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        stopSelf()
    }
}
