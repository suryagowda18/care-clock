package com.careclock.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** AlarmManager fired: create/find the dose, ring, and plan tomorrow. */
class DoseAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val medicineId = intent.getLongExtra(EXTRA_MEDICINE_ID, -1L)
        if (medicineId <= 0L) return

        val db = Db.get(context)
        val medicine = db.getMedicine(medicineId) ?: return
        if (!medicine.active) return

        val dueDay = intent.getStringExtra(EXTRA_DUE_DAY) ?: TimeUtil.dayKey()
        val dueMillis = intent.getLongExtra(
            EXTRA_DUE_MILLIS,
            TimeUtil.millisForToday(medicine.hour, medicine.minute)
        )
        val doseId = db.ensureDose(medicine, dueDay, dueMillis)
        if (doseId <= 0L) return

        val dose = db.getDose(doseId) ?: return
        if (dose.status != "taken" && dose.status != "skipped") {
            Notifications.show(context, dose)
        }
        Reminders.scheduleNext(context, medicine)
    }
}

/** Notification buttons: Taken / Snooze / Skip. */
class DoseActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val doseId = intent.getLongExtra(EXTRA_DOSE_ID, -1L)
        if (doseId <= 0L) return
        val db = Db.get(context)
        val dose = db.getDose(doseId) ?: return

        when (intent.action) {
            ACTION_TAKEN -> {
                db.markTaken(doseId)
                db.log(
                    "User",
                    "Medicine taken",
                    "${dose.name} \u00b7 ${TimeUtil.qty(dose.qty)} ${dose.unit}"
                )
                Reminders.cancelSnooze(context, dose.medicineId)
                Notifications.cancel(context, doseId)
            }
            ACTION_SNOOZE -> {
                val until = Reminders.scheduleSnooze(
                    context, dose, Prefs.snoozeMinutes(context)
                )
                db.log("User", "Dose snoozed", "${dose.name} until ${TimeUtil.timeOnly(until)}")
                Notifications.cancel(context, doseId)
            }
            ACTION_SKIP -> {
                db.markSkipped(doseId)
                db.log("User", "Dose skipped", dose.name)
                Reminders.cancelSnooze(context, dose.medicineId)
                Notifications.cancel(context, doseId)
            }
            ACTION_DISMISS -> {
                Reminders.scheduleSnooze(context, dose, Prefs.snoozeMinutes(context))
                Notifications.cancel(context, doseId)
            }
        }
        context.sendBroadcast(
            Intent(ACTION_DATA_CHANGED).setPackage(context.packageName)
        )
    }
}

/** After a reboot / time change, put all daily alarms back. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Notifications.ensureChannel(context)
        Db.get(context).ensureTodayDoses()
        Reminders.scheduleAll(context)
    }
}
