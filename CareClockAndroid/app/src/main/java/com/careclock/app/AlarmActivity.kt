package com.careclock.app

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class AlarmActivity : AppCompatActivity() {

    private var dose: Dose? = null
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val handler = Handler(Looper.getMainLooper())

    private val clockTicker = object : Runnable {
        override fun run() {
            findViewById<TextView>(R.id.alarmClock)?.text = TimeUtil.clock()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_alarm)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
                keyguard?.requestDismissKeyguard(this, null)
            } catch (_: Exception) {
            }
        }

        val doseId = intent.getLongExtra(EXTRA_DOSE_ID, -1L)
        val loaded = if (doseId > 0L) Db.get(this).getDose(doseId) else null
        if (loaded == null || loaded.status == "taken" || loaded.status == "skipped") {
            finish()
            return
        }
        dose = loaded
        bind(loaded)

        findViewById<MaterialButton>(R.id.alarmTaken).setOnClickListener { onTaken() }
        findViewById<MaterialButton>(R.id.alarmSnooze).setOnClickListener { onSnooze() }
        findViewById<MaterialButton>(R.id.alarmSkip).setOnClickListener { onSkip() }

        handler.post(clockTicker)
    }

    private fun bind(dose: Dose) {
        findViewById<TextView>(R.id.alarmClock).text = TimeUtil.clock()
        findViewById<TextView>(R.id.alarmName).text = dose.name
        findViewById<TextView>(R.id.alarmQty).text =
            "${TimeUtil.qty(dose.qty)} ${dose.unit}"
        findViewById<TextView>(R.id.alarmFood).text = Foods.label(dose.food)
        findViewById<TextView>(R.id.alarmScheduled).text =
            "Scheduled for ${TimeUtil.dueLabel(dose.dueMillis)}"
        findViewById<MaterialButton>(R.id.alarmSnooze).text =
            "Snooze ${Prefs.snoozeMinutes(this)} min"

        val noteView = findViewById<TextView>(R.id.alarmNote)
        if (dose.note.isBlank()) {
            noteView.visibility = View.GONE
        } else {
            noteView.text = dose.note
            noteView.visibility = View.VISIBLE
        }

        val photoView = findViewById<ImageView>(R.id.alarmPhoto)
        val bitmap = PhotoStore.load(dose.photo, 900)
        if (bitmap != null) {
            photoView.setImageBitmap(bitmap)
            photoView.visibility = View.VISIBLE
        } else {
            photoView.visibility = View.GONE
        }
    }

    override fun onStart() {
        super.onStart()
        startRinging()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val doseId = intent.getLongExtra(EXTRA_DOSE_ID, -1L)
        val loaded = if (doseId > 0L) Db.get(this).getDose(doseId) else null
        if (loaded == null || loaded.status == "taken" || loaded.status == "skipped") {
            finish()
            return
        }
        stopRinging()
        dose = loaded
        bind(loaded)
        startRinging()
    }

    override fun onStop() {
        stopRinging()
        super.onStop()
    }

    override fun onDestroy() {
        handler.removeCallbacks(clockTicker)
        stopRinging()
        super.onDestroy()
    }

    @Deprecated("Back navigation")
    override fun onBackPressed() {
        // Closing the alarm without deciding is treated as a snooze, never a silent skip.
        onSnooze()
    }

    private fun onTaken() {
        val current = dose ?: return
        val db = Db.get(this)
        db.markTaken(current.id)
        db.log(
            "User", "Medicine taken",
            "${current.name} \u00b7 ${TimeUtil.qty(current.qty)} ${current.unit}"
        )
        Notifications.cancel(this, current.id)
        Reminders.cancelSnooze(this, current.medicineId)
        toast("Recorded at ${TimeUtil.clock()}. Well done.")
        finish()
    }

    private fun onSnooze() {
        val current = dose ?: return
        val minutes = Prefs.snoozeMinutes(this)
        Reminders.scheduleSnooze(this, current, minutes)
        Db.get(this).log("User", "Dose snoozed", "${current.name} for $minutes min")
        Notifications.cancel(this, current.id)
        toast("Reminder again in $minutes minutes")
        finish()
    }

    private fun onSkip() {
        val current = dose ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle("Skip ${current.name}?")
            .setMessage("This dose will not be reminded again today.")
            .setNegativeButton("Go back", null)
            .setPositiveButton("Skip dose") { _, _ ->
                val db = Db.get(this)
                db.markSkipped(current.id)
                db.log("User", "Dose skipped", current.name)
                Notifications.cancel(this, current.id)
                Reminders.cancelSnooze(this, current.medicineId)
                toast("Dose skipped")
                finish()
            }
            .show()
    }

    private fun startRinging() {
        if (player != null) return
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@AlarmActivity, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (_: Exception) {
            player = null
        }
        try {
            vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0, 700, 400, 700), 0)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(longArrayOf(0, 700, 400, 700), 0)
            }
        } catch (_: Exception) {
        }
    }

    private fun stopRinging() {
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        try {
            vibrator?.cancel()
        } catch (_: Exception) {
        }
        vibrator = null
    }

    private fun toast(text: String) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show()
    }
}
