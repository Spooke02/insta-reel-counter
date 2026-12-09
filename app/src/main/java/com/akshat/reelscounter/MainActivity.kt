package com.akshat.reelscounter

import android.app.AlertDialog
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private lateinit var btnAction: Button
    private lateinit var tvStatus: TextView
    private lateinit var dashboard: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        btnAction = findViewById(R.id.btnAction)
        tvStatus = findViewById(R.id.tvStatus)
        dashboard = findViewById(R.id.dashboardContainer)

        btnAction.setOnClickListener { handleButtonClick() }
        CounterStore.migrateIfNeeded(this)

        if (!hasSeenDisclosure()) showAccessibilityDisclosure()
    }

    override fun onResume() {
        super.onResume()
        val allGranted = hasOverlayPermission() && hasUsageStatsPermission() && hasWriteSecureSettings()

        if (allGranted) {
            btnAction.visibility = View.GONE
            tvStatus.visibility = View.GONE
            dashboard.visibility = View.VISIBLE
            if (!OverlayService.isRunning) {
                startForegroundService(Intent(this, OverlayService::class.java))
            }
            populateDashboard()
        } else {
            dashboard.visibility = View.GONE
            btnAction.visibility = View.VISIBLE
            tvStatus.visibility = View.VISIBLE
            updatePermissionUI()
        }
    }

    // ── Accessibility Disclosure ─────────────────────────────────────────────

    private fun hasSeenDisclosure(): Boolean =
        getSharedPreferences("prefs", MODE_PRIVATE).getBoolean("disclosure_seen", false)

    private fun showAccessibilityDisclosure() {
        AlertDialog.Builder(this)
            .setTitle("How Reel Counter Works")
            .setMessage(
                "This app uses Android's Accessibility Service to detect when you scroll " +
                "to a new short video in Instagram, YouTube, or Snapchat.\n\n" +
                "What it does:\n" +
                "• Detects video scroll events to count videos watched\n" +
                "• Automatically enables only while a supported app is open\n\n" +
                "What it does NOT do:\n" +
                "• Does not collect or share any personal data\n" +
                "• Does not read text, messages, or passwords\n" +
                "• Does not send any data to external servers\n\n" +
                "All processing happens locally on your device. " +
                "No data ever leaves your phone."
            )
            .setPositiveButton("I Understand") { _, _ ->
                getSharedPreferences("prefs", MODE_PRIVATE)
                    .edit().putBoolean("disclosure_seen", true).apply()
            }
            .setCancelable(false)
            .show()
    }

    // ── Permission UI ────────────────────────────────────────────────────────

    private fun updatePermissionUI() {
        when {
            !hasOverlayPermission() -> {
                tvStatus.text = "Step 1/3: Grant overlay permission so the counter can float over apps."
                btnAction.text = "Grant Overlay Permission"
            }
            !hasUsageStatsPermission() -> {
                tvStatus.text = "Step 2/3: Grant Usage Access so the app detects when Instagram/YouTube/Snapchat is open."
                btnAction.text = "Grant Usage Access"
            }
            !hasWriteSecureSettings() -> {
                tvStatus.text = "Step 3/3: Run this ADB command (one-time):\n\nadb shell pm grant com.akshat.reelscounter android.permission.WRITE_SECURE_SETTINGS\n\nThis auto-disables accessibility when you leave supported apps, so banking apps work fine."
                btnAction.text = "Open App Settings"
            }
        }
    }

    private fun handleButtonClick() {
        when {
            !hasOverlayPermission() -> startActivity(Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")
            ))
            !hasUsageStatsPermission() -> startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            !hasWriteSecureSettings() -> startActivity(Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")
            ))
        }
    }

    // ── Dashboard ────────────────────────────────────────────────────────────

    private fun populateDashboard() {
        // Today totals
        val todayCount = CounterStore.getTodayAll(this)
        val todayTime = CounterStore.getTimeTodayAll(this)
        findViewById<TextView>(R.id.tvTodayCount).text = "$todayCount"
        findViewById<TextView>(R.id.tvTodayTime).text = CounterStore.formatTime(todayTime)

        // Week / all time
        findViewById<TextView>(R.id.tvWeekCount).text = "${CounterStore.getWeek(this)}"
        findViewById<TextView>(R.id.tvAllTimeCount).text = "${CounterStore.getAllTime(this)}"

        // Per-app breakdown
        val breakdown = findViewById<LinearLayout>(R.id.appBreakdown)
        breakdown.removeAllViews()
        for (app in SupportedApps.ALL) {
            val count = CounterStore.getToday(this, app.pkg)
            val time = CounterStore.getTimeToday(this, app.pkg)
            if (count > 0 || time > 0) {
                breakdown.addView(makeAppRow(app, count, time))
            }
        }
        // If no data yet, show supported apps
        if (breakdown.childCount == 0) {
            val hint = TextView(this).apply {
                text = "Supported: ${SupportedApps.ALL.joinToString(", ") { "${it.icon} ${it.label}" }}"
                textSize = 13f
                setTextColor(0xFF999999.toInt())
                setPadding(0, 0, 0, dp(12))
            }
            breakdown.addView(hint)
        }

        // History
        populateHistory()

        // Fun facts
        populateFacts()
    }

    private fun makeAppRow(app: SupportedApps.AppDef, count: Int, timeSec: Int): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setBackgroundResource(R.drawable.card_bg)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.bottomMargin = dp(8)
            layoutParams = lp

            addView(TextView(this@MainActivity).apply {
                text = "${app.icon} ${app.label}"
                textSize = 15f
                setTextColor(0xFF222222.toInt())
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(this@MainActivity).apply {
                text = "$count ${app.shortName.lowercase()}s"
                textSize = 14f
                setTextColor(0xFF555555.toInt())
                setPadding(dp(8), 0, 0, 0)
            })
            addView(TextView(this@MainActivity).apply {
                text = CounterStore.formatTime(timeSec)
                textSize = 14f
                setTextColor(0xFF999999.toInt())
                setPadding(dp(12), 0, 0, 0)
            })
        }
    }

    private fun populateHistory() {
        val container = findViewById<LinearLayout>(R.id.historyContainer)
        container.removeAllViews()
        val days = CounterStore.getLastNDays(7)
        val dayNames = SimpleDateFormat("EEE", Locale.getDefault())
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val maxCount = days.maxOf { CounterStore.getDayAll(this, it) }.coerceAtLeast(1)

        for (date in days) {
            val count = CounterStore.getDayAll(this, date)
            val time = CounterStore.getTimeDayAll(this, date)
            val cal = Calendar.getInstance().apply { this.time = dateFmt.parse(date)!! }
            val dayLabel = if (date == days[0]) "Today" else dayNames.format(cal.time)

            container.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(4))

                addView(TextView(this@MainActivity).apply {
                    text = dayLabel
                    textSize = 13f
                    setTextColor(0xFF666666.toInt())
                    layoutParams = LinearLayout.LayoutParams(dp(48), LinearLayout.LayoutParams.WRAP_CONTENT)
                })

                // Bar
                addView(View(this@MainActivity).apply {
                    setBackgroundColor(0xFFE1306C.toInt())
                    val barWidth = if (count > 0) (count.toFloat() / maxCount * dp(140)).toInt().coerceAtLeast(dp(4)) else dp(2)
                    layoutParams = LinearLayout.LayoutParams(barWidth, dp(14)).apply {
                        marginStart = dp(8); marginEnd = dp(8)
                    }
                })

                addView(TextView(this@MainActivity).apply {
                    text = "$count"
                    textSize = 13f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(0xFF333333.toInt())
                })

                addView(TextView(this@MainActivity).apply {
                    text = if (time > 0) " · ${CounterStore.formatTime(time)}" else ""
                    textSize = 12f
                    setTextColor(0xFF999999.toInt())
                })
            })
        }
    }

    private fun populateFacts() {
        val tv = findViewById<TextView>(R.id.tvFacts)
        val allTime = CounterStore.getAllTime(this)
        val totalSec = CounterStore.getAllTimeSeconds(this)
        val todayCount = CounterStore.getTodayAll(this)
        val todaySec = CounterStore.getTimeTodayAll(this)

        val facts = mutableListOf<String>()

        if (allTime > 0) {
            facts.add("• You've watched $allTime short videos in total")
        }
        if (totalSec > 3600) {
            val hours = totalSec / 3600
            facts.add("• That's ${hours}+ hours of your life on short videos")
        }
        if (todayCount > 0) {
            val avgSec = if (todaySec > 0) todaySec / todayCount else 20
            facts.add("• Avg ${avgSec}s per video today")
        }
        if (todayCount >= 50) {
            facts.add("• 50+ videos today — maybe take a break?")
        } else if (todayCount >= 20) {
            facts.add("• ${todayCount} videos — you're scrolling quite a bit")
        }

        // Per-app favorites
        val favorite = SupportedApps.ALL
            .maxByOrNull { CounterStore.getAllTimeForApp(this, it.pkg) }
        if (favorite != null && CounterStore.getAllTimeForApp(this, favorite.pkg) > 0) {
            facts.add("• Most watched on: ${favorite.icon} ${favorite.label}")
        }

        if (allTime == 0) {
            facts.add("• Open Instagram, YouTube, or Snapchat to start tracking")
            facts.add("• The counter pill appears automatically")
        }

        tv.text = facts.joinToString("\n")
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun hasOverlayPermission() = Settings.canDrawOverlays(this)

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName
        ) == AppOpsManager.MODE_ALLOWED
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
