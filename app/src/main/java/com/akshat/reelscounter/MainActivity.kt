package com.akshat.reelscounter

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var btnAction: Button
    private lateinit var tvStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        btnAction = findViewById(R.id.btnAction)
        tvStatus = findViewById(R.id.tvStatus)

        btnAction.setOnClickListener { handleButtonClick() }
    }

    override fun onResume() {
        super.onResume()
        updateUI()

        // If all permissions are granted, start the overlay service and close
        if (hasOverlayPermission() && hasUsageStatsPermission() && hasAccessibilityPermission()) {
            if (!OverlayService.isRunning) {
                startForegroundService(Intent(this, OverlayService::class.java))
            }
            // Close after a short delay so user sees "All set!" message
            btnAction.postDelayed({ finish() }, 800)
        }
    }

    private fun updateUI() {
        when {
            !hasOverlayPermission() -> {
                tvStatus.text = "Step 1/3: Grant overlay permission so the counter can float over Instagram."
                btnAction.text = "Grant Overlay Permission"
            }
            !hasUsageStatsPermission() -> {
                tvStatus.text = "Step 2/3: Grant Usage Access so the app can detect when Instagram is open."
                btnAction.text = "Grant Usage Access"
            }
            !hasAccessibilityPermission() -> {
                tvStatus.text = "Step 3/3: Enable Accessibility Service so the app can detect Reels."
                btnAction.text = "Enable Accessibility Service"
            }
            else -> {
                tvStatus.text = "✅ All set! The counter is running. You can close this screen."
                btnAction.text = "Close"
            }
        }
    }

    private fun handleButtonClick() {
        when {
            !hasOverlayPermission() -> {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            }
            !hasUsageStatsPermission() -> {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
            !hasAccessibilityPermission() -> {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            else -> finish()
        }
    }

    private fun hasOverlayPermission(): Boolean =
        Settings.canDrawOverlays(this)

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun hasAccessibilityPermission(): Boolean {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabledServices.contains(packageName)
    }
}
