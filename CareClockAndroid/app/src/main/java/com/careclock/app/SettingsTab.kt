package com.careclock.app

import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

internal fun MainActivity.buildSettingsTab() {
    clockLabel = null
    countdownLabel = null
    countdownTarget = 0L

    val scroll = ScrollView(this).apply { isFillViewport = true; clipToPadding = false }
    val content = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(24))
    }
    scroll.addView(content)
    container.removeAllViews()
    container.addView(scroll)

    content.addView(label("Settings", 22f, R.color.ink, true))
    content.addView(
        label("Reminder behaviour and data on this phone.", 12f, R.color.muted),
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) }
    )

    // ------------------------------------------------------------ reminders
    val reminderCard = content.addCard(padH = 18, padV = 14)
    reminderCard.addView(label("Reminders", 14f, R.color.ink, true))
    reminderCard.addView(
        stepperRow(
            "Snooze length",
            "Wait this long after pressing snooze",
            Prefs.snoozeMinutes(this), "min", 5, 5, 120
        ) {
            withGuardian("change reminder settings", onDenied = { refreshCurrentTab() }) {
                Prefs.setSnoozeMinutes(this, it)
                toast("Snooze set to $it minutes")
            }
        })
    reminderCard.addView(divider())
    reminderCard.addView(
        stepperRow(
            "Missed dose after",
            "Mark a dose as missed if it is not taken in time",
            Prefs.graceMinutes(this), "min", 15, 15, 360
        ) {
            withGuardian("change reminder settings", onDenied = { refreshCurrentTab() }) {
                Prefs.setGraceMinutes(this, it)
            }
        }
    )
    reminderCard.addView(divider())
    val testButton = button("Send test reminder", BtnKind.SECONDARY)
    testButton.setOnClickListener {
        if (!notificationPermissionGranted()) {
            ensureNotificationPermission()
            toast("Allow notifications first")
        } else {
            Notifications.showTest(this)
            toast("Test reminder sent")
        }
    }
    reminderCard.addView(
        testButton,
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) }
    )

    // ------------------------------------------------------------ permissions
    val permissionCard = content.addCard(padH = 18, padV = 14)
    permissionCard.addView(label("Permissions", 14f, R.color.ink, true))
    permissionCard.addView(
        divider(),
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(1)
        ).apply { topMargin = dp(8); bottomMargin = dp(4) }
    )

    val notificationsOk = notificationPermissionGranted()
    permissionRow(
        permissionCard,
        "Notifications",
        if (notificationsOk) "Allowed. Alarms can appear on the screen."
        else "Off. Alarms cannot appear until this is allowed.",
        notificationsOk,
        if (notificationsOk) "Open notification settings" else "Allow notifications"
    ) {
        if (notificationsOk) openNotificationSettings() else ensureNotificationPermission()
    }

    permissionCard.addView(divider())
    val exactOk = Reminders.canScheduleExact(this)
    permissionRow(
        permissionCard,
        "Exact alarms",
        if (exactOk) "Alarms fire at the exact minute you chose."
        else "This phone may delay alarms a little. Allow exact alarms for precise timing.",
        exactOk,
        if (exactOk) null else "Allow exact alarms"
    ) {
        openExactAlarmSettings()
    }

    permissionCard.addView(divider())
    permissionCard.addView(
        label(
            "Android may also ask you to allow notifications on the lock screen. " +
                "Care Clock never sends anything to the internet.",
            10f, R.color.muted
        )
    )

    // ------------------------------------------------------------ data
    val dataCard = content.addCard(padH = 18, padV = 14)
    dataCard.addView(label("Data", 14f, R.color.ink, true))
    dataCard.addView(
        label(
            "Medicines, photos and dose history are stored only on this phone. " +
                "There is no account and no cloud sync.",
            11f, R.color.muted
        ),
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) }
    )
    val clearButton = button("Clear all data", BtnKind.DANGER)
    clearButton.setOnClickListener {
        withGuardian("clear all data") {
            MaterialAlertDialogBuilder(this)
                .setTitle("Delete everything?")
                .setMessage(
                    "All medicines, photos and dose history will be removed from this " +
                        "phone. This cannot be undone."
                )
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete everything") { _, _ ->
                    Reminders.cancelAll(this)
                    Notifications.cancelAll(this)
                    db.clearAll()
                    PhotoStore.deleteAll(this)
                    db.log("Family", "All data cleared", "")
                    toast("All data cleared")
                    showTab("home")
                }
                .show()
        }
    }
    dataCard.addView(
        clearButton,
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) }
    )

    // ------------------------------------------------------------ about
    val version = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0"
    } catch (_: Exception) {
        "1.0"
    }
    val aboutCard = content.addCard(padH = 18, padV = 14)
    aboutCard.addView(label("About Care Clock", 14f, R.color.ink, true))
    aboutCard.addView(
        label("Version $version", 11f, R.color.muted),
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4) }
    )
    aboutCard.addView(
        label(
            "Care Clock is a reminder helper, not medical advice. Always follow the " +
                "instructions from your doctor or pharmacist.",
            10f, R.color.muted
        ),
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) }
    )
}

private fun MainActivity.permissionRow(
    parent: LinearLayout,
    title: String,
    detail: String,
    ok: Boolean,
    actionText: String?,
    onAction: () -> Unit
) {
    val block = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(8), 0, dp(4))
    }
    val top = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    top.addView(label(title, 13f, R.color.ink, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    val chip = statusChip(if (ok) "taken" else "missed").apply {
        text = if (ok) "Allowed" else "Needs action"
    }
    top.addView(chip)
    block.addView(top)
    block.addView(
        label(detail, 10f, R.color.muted),
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(3) }
    )
    if (actionText != null) {
        val action = button(actionText, BtnKind.GHOST, small = true)
        action.setOnClickListener { onAction() }
        block.addView(
            action,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        )
    }
    parent.addView(block)
}

private fun MainActivity.stepperRow(
    title: String,
    subtitle: String,
    value: Int,
    unit: String,
    step: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit
): android.view.View {
    var current = value
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(8), 0, dp(8))
    }
    val textColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    textColumn.addView(label(title, 13f, R.color.ink, true))
    textColumn.addView(label(subtitle, 10f, R.color.muted))
    row.addView(textColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

    val controls = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val valueLabel = label("$value $unit", 12f, R.color.ink, true).apply {
        gravity = Gravity.CENTER
        minWidth = dp(62)
    }
    val minus = button("\u2212", BtnKind.GHOST, small = true).apply {
        textSize = 18f
        setOnClickListener {
            val next = (current - step).coerceAtLeast(min)
            if (next != current) {
                current = next
                valueLabel.text = "$next $unit"
                onChange(next)
            }
        }
    }
    val plus = button("+", BtnKind.GHOST, small = true).apply {
        textSize = 18f
        setOnClickListener {
            val next = (current + step).coerceAtMost(max)
            if (next != current) {
                current = next
                valueLabel.text = "$next $unit"
                onChange(next)
            }
        }
    }
    controls.addView(minus, LinearLayout.LayoutParams(dp(38), ViewGroup.LayoutParams.WRAP_CONTENT))
    controls.addView(valueLabel)
    controls.addView(plus, LinearLayout.LayoutParams(dp(38), ViewGroup.LayoutParams.WRAP_CONTENT))
    row.addView(controls)
    return row
}
