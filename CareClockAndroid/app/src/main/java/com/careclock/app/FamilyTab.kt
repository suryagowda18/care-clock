package com.careclock.app

import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

internal fun MainActivity.buildFamilyTab() {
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

    content.addView(label("Family control", 22f, R.color.ink, true))
    content.addView(
        label("Let a family member manage medicines when needed, safely.", 12f, R.color.muted),
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) }
    )

    val enabled = Prefs.familyEnabled(this)
    val pinSet = Prefs.pinSet(this)

    val statusCard = content.addCard(padH = 18, padV = 16)
    val statusRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val icon = label(
        if (enabled && !unlocked) "\uD83D\uDD12" else "\uD83D\uDD13",
        34f,
        when {
            !enabled -> R.color.muted
            unlocked -> R.color.warn
            else -> R.color.ok
        }
    )
    statusRow.addView(
        icon,
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = dp(14) }
    )
    val statusText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    statusText.addView(
        label(
            when {
                !enabled -> "Family control is off"
                unlocked -> "Family control is ON \u00b7 unlocked"
                else -> "Family control is ON \u00b7 locked"
            },
            17f, R.color.ink, true
        )
    )
    statusText.addView(
        label(
            when {
                !enabled -> "Anyone using this phone can add, edit or remove medicines."
                unlocked -> "Changes are allowed for this session. Lock again when finished."
                else -> "Adding or changing medicines needs the family PIN."
            },
            11f, R.color.muted
        ),
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(3) }
    )
    statusText.addView(
        label(
            if (pinSet) "PIN is set" else "No PIN yet",
            10f, R.color.accent, true
        ),
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(5) }
    )
    statusRow.addView(statusText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    statusCard.addView(statusRow)

    val counts = db.todayCounts()
    val total = counts.values.sum()
    val taken = counts["taken"] ?: 0
    statusCard.addView(
        label("Today: $taken of $total doses taken", 11f, R.color.muted, true),
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) }
    )

    if (!enabled) {
        val turnOn = button("Turn on family control", BtnKind.PRIMARY)
        turnOn.setOnClickListener {
            if (!Prefs.pinSet(this)) {
                setPinFlow { ok ->
                    if (ok) enableFamilyControl()
                }
            } else {
                enableFamilyControl()
            }
        }
        statusCard.addView(
            turnOn,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        )
    } else {
        if (!unlocked) {
            val unlock = button("Unlock with PIN", BtnKind.PRIMARY)
            unlock.setOnClickListener {
                withGuardian("unlock family controls") {
                    toast("Family controls unlocked")
                    refreshCurrentTab()
                }
            }
            statusCard.addView(
                unlock,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(14) }
            )
        } else {
            val lock = button("Lock now", BtnKind.SECONDARY)
            lock.setOnClickListener {
                unlocked = false
                db.log("Family", "Family controls locked", "")
                updateFamilyBadge()
                toast("Family controls locked")
                refreshCurrentTab()
            }
            statusCard.addView(
                lock,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(14) }
            )
        }
    }

    val actionsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val pinButton = button(
        if (pinSet) "Change PIN" else "Set PIN", BtnKind.GHOST, small = true
    )
    pinButton.setOnClickListener {
        if (Prefs.familyEnabled(this) && !unlocked) {
            withGuardian("change the family PIN") {
                setPinFlow { refreshCurrentTab() }
            }
        } else {
            setPinFlow { refreshCurrentTab() }
        }
    }
    actionsRow.addView(pinButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

    if (enabled) {
        val turnOff = button("Turn off family control", BtnKind.DANGER, small = true)
        turnOff.setOnClickListener {
            withGuardian("turn off family control") {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Turn off family control?")
                    .setMessage(
                        "Anyone using this phone will be able to change medicines and settings."
                    )
                    .setNegativeButton("Keep it on", null)
                    .setPositiveButton("Turn off") { _, _ ->
                        Prefs.setFamilyEnabled(this, false)
                        unlocked = true
                        db.log("Family", "Family control turned off", "")
                        updateFamilyBadge()
                        toast("Family control is off")
                        refreshCurrentTab()
                    }
                    .show()
            }
        }
        actionsRow.addView(
            turnOff,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(8)
            }
        )
    }
    statusCard.addView(
        actionsRow,
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) }
    )

    val howCard = content.addCard(padH = 18, padV = 14)
    howCard.addView(label("How it works", 13f, R.color.ink, true))
    howCard.addView(
        label(
            "With family control on, adding, editing or removing medicines and changing " +
                "settings needs the family PIN. The person taking medicine can always press " +
                "\u201cI took it\u201d, snooze, or check the home page. Every change is " +
                "written to the activity log below.\n\nKeep the PIN somewhere safe.",
            11f, R.color.muted
        ),
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) }
    )

    content.addView(
        label("Recent family activity", 15f, R.color.ink, true),
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10); bottomMargin = dp(8) }
    )

    val logCard = content.addCard(padH = 14, padV = 10)
    val entries = db.activity(80)
    if (entries.isEmpty()) {
        logCard.addView(label("No activity yet.", 12f, R.color.muted))
    } else {
        entries.forEachIndexed { index, entry ->
            if (index > 0) logCard.addView(divider())
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
            }
            val text = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            text.addView(label("${entry.actor} \u00b7 ${entry.action}", 12f, R.color.ink, true))
            if (entry.detail.isNotBlank()) {
                text.addView(label(entry.detail, 10f, R.color.muted))
            }
            row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(
                label(TimeUtil.dateTime(entry.ts), 9f, R.color.muted),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = dp(8) }
            )
            logCard.addView(row)
        }
    }
}

private fun MainActivity.enableFamilyControl() {
    Prefs.setFamilyEnabled(this, true)
    unlocked = true
    db.log("Family", "Family control turned on", "")
    updateFamilyBadge()
    toast("Family control is on")
    refreshCurrentTab()
}
