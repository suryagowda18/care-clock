package com.careclock.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.util.Calendar

/** Exact daily alarms + snooze alarms, all through AlarmManager. */
object Reminders {
    private const val SNOOZE_OFFSET = 1_000_000

    private fun flags(): Int =
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun alarmIntent(
        context: Context,
        medicineId: Long,
        dueDay: String,
        dueMillis: Long,
        snooze: Boolean
    ): Intent {
        return Intent(context, DoseAlarmReceiver::class.java).apply {
            action = ACTION_ALARM
            data = Uri.parse("careclock://dose/$medicineId/" + if (snooze) "snooze" else "daily")
            putExtra(EXTRA_MEDICINE_ID, medicineId)
            putExtra(EXTRA_DUE_DAY, dueDay)
            putExtra(EXTRA_DUE_MILLIS, dueMillis)
        }
    }

    fun scheduleAll(context: Context) {
        val db = Db.get(context)
        db.medicines().filter { it.active }.forEach { scheduleNext(context, it) }
    }

    fun scheduleNext(context: Context, medicine: Medicine) {
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, medicine.hour)
            set(Calendar.MINUTE, medicine.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (next.timeInMillis <= System.currentTimeMillis()) {
            next.add(Calendar.DAY_OF_YEAR, 1)
        }
        val dueDay = TimeUtil.dayKey(next.timeInMillis)
        val pending = PendingIntent.getBroadcast(
            context,
            medicine.id.toInt(),
            alarmIntent(context, medicine.id, dueDay, next.timeInMillis, false),
            flags()
        )
        scheduleAlarm(context, next.timeInMillis, pending)
    }

    /** Schedules an extra reminder in [minutes] and remembers it on the dose. */
    fun scheduleSnooze(context: Context, dose: Dose, minutes: Int): Long {
        val until = System.currentTimeMillis() + minutes * 60_000L
        Db.get(context).setSnooze(dose.id, until)
        val pending = PendingIntent.getBroadcast(
            context,
            (dose.medicineId + SNOOZE_OFFSET).toInt(),
            alarmIntent(context, dose.medicineId, dose.dueDay, dose.dueMillis, true),
            flags()
        )
        scheduleAlarm(context, until, pending)
        return until
    }

    fun cancelSnooze(context: Context, medicineId: Long) {
        val intent = alarmIntent(context, medicineId, "", 0L, true)
        val pending = PendingIntent.getBroadcast(
            context,
            (medicineId + SNOOZE_OFFSET).toInt(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        pending?.cancel()
    }

    fun cancelMedicine(context: Context, medicineId: Long) {
        val daily = PendingIntent.getBroadcast(
            context,
            medicineId.toInt(),
            alarmIntent(context, medicineId, "", 0L, false),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        daily?.cancel()
        cancelSnooze(context, medicineId)
    }

    fun cancelAll(context: Context) {
        Db.get(context).medicines(includeArchived = true).forEach {
            cancelMedicine(context, it.id)
        }
    }

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return manager.canScheduleExactAlarms()
    }

    private fun scheduleAlarm(context: Context, time: Long, pending: PendingIntent) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !manager.canScheduleExactAlarms()) {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pending)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pending)
            } else {
                manager.setExact(AlarmManager.RTC_WAKEUP, time, pending)
            }
        } catch (exception: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pending)
        }
    }
}
