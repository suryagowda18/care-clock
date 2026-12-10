package com.careclock.app

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Date / time helpers used everywhere. */
object TimeUtil {
    fun dayKey(millis: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(millis))

    fun dayStart(millis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun todayStart(): Long = dayStart(System.currentTimeMillis())
    fun tomorrowStart(): Long = todayStart() + 24L * 60 * 60 * 1000

    fun timeText(hour: Int, minute: Int): String {
        val suffix = if (hour < 12) "AM" else "PM"
        val displayHour = if (hour % 12 == 0) 12 else hour % 12
        return String.format(Locale.US, "%d:%02d %s", displayHour, minute, suffix)
    }

    fun clock(millis: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(millis))

    fun clockWithSeconds(millis: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("h:mm:ss a", Locale.getDefault()).format(Date(millis))

    fun date(millis: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date(millis))

    fun shortDate(millis: Long): String =
        SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(millis))

    fun dateTime(millis: Long): String =
        SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(Date(millis))

    fun timeOnly(millis: Long): String =
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(millis))

    fun dueLabel(millis: Long): String {
        val day = dayKey(millis)
        return when (day) {
            dayKey() -> "today at ${timeOnly(millis)}"
            dayKey(tomorrowStart()) -> "tomorrow at ${timeOnly(millis)}"
            else -> "${shortDate(millis)} at ${timeOnly(millis)}"
        }
    }

    fun countdown(target: Long, now: Long = System.currentTimeMillis()): String {
        val seconds = (target - now) / 1000
        if (seconds <= 0) return "Due now"
        val minutes = seconds / 60
        if (minutes < 1) return "in less than a minute"
        if (minutes < 60) return "in $minutes min"
        val hours = minutes / 60
        val rest = minutes % 60
        if (hours < 24) return "in $hours hr" + if (rest > 0) " $rest min" else ""
        val days = hours / 24
        return "in $days day" + if (days > 1) "s" else ""
    }

    fun qty(value: Double): String {
        if (value == value.toLong().toDouble()) return value.toLong().toString()
        return String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
    }

    fun greeting(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when {
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            hour < 21 -> "Good evening"
            else -> "Good night"
        }
    }

    fun plusMinutes(minutes: Int): Long = System.currentTimeMillis() + minutes * 60_000L

    fun millisForToday(hour: Int, minute: Int): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

/** The before / after food rules. */
object Foods {
    val options = listOf(
        Triple("before", "Before food", "Take about 15-30 minutes before a meal"),
        Triple("with", "With food", "Take together with a meal"),
        Triple("after", "After food", "Take about 15-30 minutes after a meal"),
        Triple("anytime", "No food rule", "It does not matter whether you have eaten")
    )

    fun label(key: String): String =
        options.firstOrNull { it.first == key }?.second ?: "No food rule"

    fun description(key: String): String =
        options.firstOrNull { it.first == key }?.third ?: ""
}

/** Small local preferences: family PIN, snooze length, missed-dose grace. */
object Prefs {
    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences("care_clock", Context.MODE_PRIVATE)

    fun familyEnabled(context: Context): Boolean =
        prefs(context).getBoolean("family_enabled", false)

    fun setFamilyEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("family_enabled", enabled).apply()
    }

    fun pinSet(context: Context): Boolean =
        prefs(context).getString("pin_hash", null) != null

    fun setPin(context: Context, pin: String) {
        val salt = ByteArray(8).also { SecureRandom().nextBytes(it) }
        val saltHex = hex(salt)
        prefs(context).edit()
            .putString("pin_salt", saltHex)
            .putString("pin_hash", sha256(saltHex + pin))
            .apply()
    }

    fun checkPin(context: Context, pin: String): Boolean {
        val preferences = prefs(context)
        val salt = preferences.getString("pin_salt", null) ?: return false
        val stored = preferences.getString("pin_hash", null) ?: return false
        return MessageDigest.isEqual(sha256(salt + pin).toByteArray(), stored.toByteArray())
    }

    fun validPin(pin: String): Boolean = pin.length in 4..8 && pin.all { it.isDigit() }

    fun snoozeMinutes(context: Context): Int = prefs(context).getInt("snooze_minutes", 10)
    fun setSnoozeMinutes(context: Context, value: Int) {
        prefs(context).edit().putInt("snooze_minutes", value.coerceIn(1, 120)).apply()
    }

    fun graceMinutes(context: Context): Int = prefs(context).getInt("grace_minutes", 60)
    fun setGraceMinutes(context: Context, value: Int) {
        prefs(context).edit().putInt("grace_minutes", value.coerceIn(5, 360)).apply()
    }

    fun notificationsAsked(context: Context): Boolean = prefs(context).getBoolean("notifications_asked", false)
    fun setNotificationsAsked(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("notifications_asked", value).apply()
    }

    fun exactAsked(context: Context): Boolean = prefs(context).getBoolean("exact_asked", false)
    fun setExactAsked(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("exact_asked", value).apply()
    }

    private fun hex(bytes: ByteArray): String =
        bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        return digest.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }
}
