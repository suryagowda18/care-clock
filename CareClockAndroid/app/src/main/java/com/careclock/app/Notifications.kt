package com.careclock.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** Builds the big "take your medicine" notification with Taken / Snooze / Skip actions. */
object Notifications {
    const val CHANNEL_ID = "care_clock_reminders"
    private const val TEST_ID = 999_999

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_description)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 600, 300, 600)
            enableLights(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(soundUri, attributes)
        }
        manager.createNotificationChannel(channel)
    }

    fun show(context: Context, dose: Dose) {
        ensureChannel(context)
        val openIntent = Intent(context, AlarmActivity::class.java).apply {
            putExtra(EXTRA_DOSE_ID, dose.id)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            (dose.id % 500_000).toInt(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val minutes = Prefs.snoozeMinutes(context)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Time for ${dose.name}")
            .setContentText(
                "${TimeUtil.qty(dose.qty)} ${dose.unit}  \u00b7  ${Foods.label(dose.food)}"
            )
            .setSubText("Scheduled ${TimeUtil.dueLabel(dose.dueMillis)}")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(0xFF0E7490.toInt())
            .setAutoCancel(false)
            .setOngoing(true)
            .setShowWhen(true)
            .setFullScreenIntent(openPending, true)
            .setContentIntent(openPending)
            .addAction(0, "Taken", action(context, dose.id, ACTION_TAKEN, 1))
            .addAction(0, "Snooze $minutes min", action(context, dose.id, ACTION_SNOOZE, 2))
            .addAction(0, "Skip", action(context, dose.id, ACTION_SKIP, 3))

        val photo = PhotoStore.load(dose.photo, 320)
        if (photo != null) {
            builder.setLargeIcon(photo)
            builder.setStyle(
                NotificationCompat.BigPictureStyle()
                    .bigPicture(photo)
                    .setBigContentTitle("Time for ${dose.name}")
                    .setSummaryText("${TimeUtil.qty(dose.qty)} ${dose.unit}  \u00b7  ${Foods.label(dose.food)}")
            )
        } else {
            builder.setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "${TimeUtil.qty(dose.qty)} ${dose.unit}  \u00b7  ${Foods.label(dose.food)}\n" +
                        "Scheduled ${TimeUtil.dueLabel(dose.dueMillis)}"
                )
            )
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            builder.setSound(sound)
            builder.setVibrate(longArrayOf(0, 600, 300, 600))
        }

        try {
            NotificationManagerCompat.from(context).notify(dose.id.toInt(), builder.build())
        } catch (exception: SecurityException) {
            // Notification permission missing - the in-app screens still work.
        }
    }

    fun showTest(context: Context) {
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context,
            777_777,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Care Clock test reminder")
            .setContentText("This is how your medicine alarm will look and sound.")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            builder.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
        }
        try {
            NotificationManagerCompat.from(context).notify(TEST_ID, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun cancel(context: Context, doseId: Long) {
        NotificationManagerCompat.from(context).cancel(doseId.toInt())
    }

    fun cancelAll(context: Context) {
        NotificationManagerCompat.from(context).cancelAll()
    }

    private fun action(context: Context, doseId: Long, action: String, offset: Int): PendingIntent {
        val intent = Intent(context, DoseActionReceiver::class.java).apply {
            this.action = action
            data = Uri.parse("careclock://action/$doseId/$offset")
            putExtra(EXTRA_DOSE_ID, doseId)
        }
        return PendingIntent.getBroadcast(
            context,
            (doseId * 10 + offset).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
