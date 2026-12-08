package com.akshat.reelscounter

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.util.Log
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
        val overlay = hasOverlayPermission()
        val usage = hasUsageStatsPermission()
        val secure = hasWriteSecureSettings()
        Log.d("MainActivity", "perms: overlay=$overlay usage=$usage secure=$secure running=${OverlayService.isRunning}")
        updateUI()

        if (overlay && usage && secure) {
            if (!OverlayService.isRunning) {
                Log.d("MainActivity", "Starting OverlayService")
                startForegroundService(Intent(this, OverlayService::class.java))
            }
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
            !hasWriteSecureSettings() -> {
                tvStatus.text = "Step 3/3: Grant via ADB (one-time):\n\nadb shell pm grant com.akshat.reelscounter android.permission.WRITE_SECURE_SETTINGS\n\nThis lets the app auto-disable accessibility when you leave Instagram, so banking apps work fine."
                btnAction.text = "Open App Settings"
            }
            else -> {
                tvStatus.text = "✅ All set! The counter is running.\n\nAccessibility auto-enables on Instagram and auto-disables when you leave — banking apps will work normally."
                btnAction.text = "Close"
            }
        }
    }

    private fun handleButtonClick() {
        when {
            !hasOverlayPermission() -> {
                startActivity(Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                ))
            }
            !hasUsageStatsPermission() -> {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
            !hasWriteSecureSettings() -> {
                startActivity(Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName")
                ))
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

    private fun hasWriteSecureSettings(): Boolean {
        return try {
            val current = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
            Settings.Secure.putString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, current)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
