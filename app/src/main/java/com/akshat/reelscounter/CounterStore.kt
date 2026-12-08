package com.akshat.reelscounter

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.*

object CounterStore {
    private const val PREFS = "reels_counter_v2"
    private val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun today(): String = dateFmt.format(Date())

    // ── Per-app daily count ──────────────────────────────────────────────────

    private fun dayKey(date: String, pkg: String) = "count_${date}_$pkg"

    fun increment(ctx: Context, pkg: String) {
        val p = prefs(ctx)
        val d = today()
        val key = dayKey(d, pkg)
        p.edit().putInt(key, p.getInt(key, 0) + 1).apply()
        ensureDateTracked(p, d)
    }

    fun getToday(ctx: Context, pkg: String): Int =
        prefs(ctx).getInt(dayKey(today(), pkg), 0)

    fun getTodayAll(ctx: Context): Int =
        SupportedApps.PACKAGES.sumOf { getToday(ctx, it) }

    fun getDay(ctx: Context, date: String, pkg: String): Int =
        prefs(ctx).getInt(dayKey(date, pkg), 0)

    fun getDayAll(ctx: Context, date: String): Int =
        SupportedApps.PACKAGES.sumOf { getDay(ctx, date, it) }

    // ── Time tracking (seconds per app per day) ──────────────────────────────

    private fun timeKey(date: String, pkg: String) = "time_${date}_$pkg"

    fun addTime(ctx: Context, pkg: String, seconds: Int) {
        val p = prefs(ctx)
        val d = today()
        val key = timeKey(d, pkg)
        p.edit().putInt(key, p.getInt(key, 0) + seconds).apply()
        ensureDateTracked(p, d)
    }

    fun getTimeToday(ctx: Context, pkg: String): Int =
        prefs(ctx).getInt(timeKey(today(), pkg), 0)

    fun getTimeTodayAll(ctx: Context): Int =
        SupportedApps.PACKAGES.sumOf { getTimeToday(ctx, it) }

    fun getTimeDay(ctx: Context, date: String, pkg: String): Int =
        prefs(ctx).getInt(timeKey(date, pkg), 0)

    fun getTimeDayAll(ctx: Context, date: String): Int =
        SupportedApps.PACKAGES.sumOf { getTimeDay(ctx, date, it) }

    // ── History (last N days) ────────────────────────────────────────────────

    fun getLastNDays(n: Int): List<String> {
        val cal = Calendar.getInstance()
        return (0 until n).map {
            val d = dateFmt.format(cal.time)
            cal.add(Calendar.DAY_OF_YEAR, -1)
            d
        }
    }

    fun getAllTime(ctx: Context): Int {
        val p = prefs(ctx)
        return p.all.entries
            .filter { it.key.startsWith("count_") }
            .sumOf { (it.value as? Int) ?: 0 }
    }

    fun getAllTimeForApp(ctx: Context, pkg: String): Int {
        val p = prefs(ctx)
        return p.all.entries
            .filter { it.key.startsWith("count_") && it.key.endsWith("_$pkg") }
            .sumOf { (it.value as? Int) ?: 0 }
    }

    fun getAllTimeSeconds(ctx: Context): Int {
        val p = prefs(ctx)
        return p.all.entries
            .filter { it.key.startsWith("time_") }
            .sumOf { (it.value as? Int) ?: 0 }
    }

    // ── Week ─────────────────────────────────────────────────────────────────

    fun getWeek(ctx: Context): Int {
        val cal = Calendar.getInstance()
        cal.set(Calendar.DAY_OF_WEEK, cal.firstDayOfWeek)
        return getLastNDays(7).sumOf { getDayAll(ctx, it) }
    }

    // ── Migrate old data ─────────────────────────────────────────────────────

    fun migrateIfNeeded(ctx: Context) {
        val oldPrefs = ctx.getSharedPreferences("reels_counter", Context.MODE_PRIVATE)
        val oldToday = oldPrefs.getInt("count_today", 0)
        val oldAll = oldPrefs.getInt("count_all_time", 0)
        if (oldAll > 0) {
            val p = prefs(ctx)
            val d = today()
            val igPkg = "com.instagram.android"
            p.edit()
                .putInt(dayKey(d, igPkg), oldToday + p.getInt(dayKey(d, igPkg), 0))
                .apply()
            oldPrefs.edit().putInt("count_all_time", 0).apply()
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private fun ensureDateTracked(p: SharedPreferences, date: String) {
        val dates = p.getStringSet("tracked_dates", mutableSetOf()) ?: mutableSetOf()
        if (!dates.contains(date)) {
            p.edit().putStringSet("tracked_dates", dates + date).apply()
        }
    }

    fun formatTime(totalSeconds: Int): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        return when {
            h > 0 -> "${h}h ${m}m"
            m > 0 -> "${m}m"
            else -> "<1m"
        }
    }

    // backward compat
    fun getToday(ctx: Context): Int = getTodayAll(ctx)
}
