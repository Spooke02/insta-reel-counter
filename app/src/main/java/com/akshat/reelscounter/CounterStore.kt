package com.akshat.reelscounter

import android.content.Context
import java.text.SimpleDateFormat
import java.util.*

object CounterStore {
    private const val PREFS_NAME = "reels_counter"
    private const val KEY_TODAY = "count_today"
    private const val KEY_WEEK = "count_week"
    private const val KEY_ALL_TIME = "count_all_time"
    private const val KEY_LAST_DATE = "last_date"
    private const val KEY_WEEK_START = "week_start"

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    private fun today(): String = dateFormat.format(Date())

    private fun weekStart(): String {
        val cal = Calendar.getInstance()
        cal.set(Calendar.DAY_OF_WEEK, cal.firstDayOfWeek)
        return dateFormat.format(cal.time)
    }

    private fun rolloverIfNeeded(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastDate = prefs.getString(KEY_LAST_DATE, "") ?: ""
        val todayStr = today()
        val weekStartStr = weekStart()
        val storedWeekStart = prefs.getString(KEY_WEEK_START, weekStartStr) ?: weekStartStr

        if (lastDate != todayStr) {
            val editor = prefs.edit()
            // New day — reset today counter
            editor.putInt(KEY_TODAY, 0)
            editor.putString(KEY_LAST_DATE, todayStr)

            // New week — reset week counter
            if (storedWeekStart != weekStartStr) {
                editor.putInt(KEY_WEEK, 0)
                editor.putString(KEY_WEEK_START, weekStartStr)
            }
            editor.apply()
        }
    }

    fun increment(context: Context) {
        rolloverIfNeeded(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = prefs.getInt(KEY_TODAY, 0) + 1
        val week = prefs.getInt(KEY_WEEK, 0) + 1
        val allTime = prefs.getInt(KEY_ALL_TIME, 0) + 1
        prefs.edit()
            .putInt(KEY_TODAY, today)
            .putInt(KEY_WEEK, week)
            .putInt(KEY_ALL_TIME, allTime)
            .apply()
    }

    fun getToday(context: Context): Int {
        rolloverIfNeeded(context)
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_TODAY, 0)
    }

    fun getWeek(context: Context): Int {
        rolloverIfNeeded(context)
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_WEEK, 0)
    }

    fun getAllTime(context: Context): Int {
        rolloverIfNeeded(context)
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_ALL_TIME, 0)
    }

    fun resetToday(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val todayCount = prefs.getInt(KEY_TODAY, 0)
        val weekCount = (prefs.getInt(KEY_WEEK, 0) - todayCount).coerceAtLeast(0)
        val allTime = (prefs.getInt(KEY_ALL_TIME, 0) - todayCount).coerceAtLeast(0)
        prefs.edit()
            .putInt(KEY_TODAY, 0)
            .putInt(KEY_WEEK, weekCount)
            .putInt(KEY_ALL_TIME, allTime)
            .apply()
    }
}
