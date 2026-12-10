package com.careclock.app

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

internal fun MainActivity.buildMedicinesTab() {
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

    val header = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val headerText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    headerText.addView(label("Medicines", 22f, R.color.ink, true))
    val medicines = db.medicines()
    val activeCount = medicines.count { it.active }
    headerText.addView(
        label(
            if (medicines.isEmpty()) "No medicines yet"
            else "$activeCount active  \u00b7  ${medicines.size} total",
            12f, R.color.muted
        )
    )
    header.addView(headerText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    val addButton = button("+ Add", BtnKind.PRIMARY, small = true)
    addButton.setOnClickListener { openAddMedicine() }
    header.addView(addButton)
    content.addView(
        header,
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(14) }
    )

    if (medicines.isEmpty()) {
        val empty = content.addCard(padH = 20, padV = 20)
        empty.addView(label("Add your first medicine", 18f, R.color.ink, true))
        empty.addView(
            label(
                "Enter the name, choose a time, set how many to take, pick a food rule " +
                    "and add a photo. It takes less than a minute.",
                12f, R.color.muted
            ),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        )
        val cta = button("Add medicine", BtnKind.PRIMARY)
        cta.setOnClickListener { openAddMedicine() }
        empty.addView(
            cta,
            LinearLayout.LayoutParams(dp(180), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            }
        )
        return
    }

    for (medicine in medicines) {
        content.addView(
            medicineCard(medicine),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        )
    }
}

private fun MainActivity.medicineCard(medicine: Medicine): View {
    val card = card()
    val body = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(14), dp(14), dp(12))
    }

    val top = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    val photo = PhotoStore.load(medicine.photo, 200)
    if (photo != null) {
        val image = roundedImage(62)
        image.setImageBitmap(photo)
        top.addView(image, LinearLayout.LayoutParams(dp(62), dp(62)).apply { rightMargin = dp(12) })
    } else {
        val icon = pillPlaceholder(56)
        top.addView(icon, LinearLayout.LayoutParams(dp(56), dp(56)).apply { rightMargin = dp(12) })
    }

    val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val nameRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    nameRow.addView(label(medicine.name, 17f, R.color.ink, true))
    if (!medicine.active) {
        val paused = statusChip("skipped").apply { text = "Paused" }
        nameRow.addView(
            paused,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(8) }
        )
    }
    column.addView(nameRow)
    column.addView(label("Every day at ${TimeUtil.timeText(medicine.hour, medicine.minute)}", 12f, R.color.muted))
    column.addView(
        label(
            "${TimeUtil.qty(medicine.quantity)} ${medicine.unit}   \u00b7   ${Foods.label(medicine.food)}",
            12f, R.color.muted
        )
    )
    val next = db.nextForMedicine(medicine.id)
    column.addView(
        label(
            when {
                !medicine.active -> "Reminders are paused"
                next != null -> "Next: ${TimeUtil.dueLabel(next.snoozeUntil ?: next.dueMillis)}"
                else -> "No upcoming dose"
            },
            11f, if (medicine.active) R.color.accent else R.color.muted, true
        ),
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4) }
    )
    top.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    body.addView(top)

    val actions = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
    }
    val edit = button("Edit", BtnKind.SECONDARY, small = true)
    edit.setOnClickListener { openEditMedicine(medicine) }
    actions.addView(edit, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

    val toggle = button(
        if (medicine.active) "Pause" else "Resume",
        BtnKind.GHOST, small = true
    )
    toggle.setOnClickListener {
        withGuardian(if (medicine.active) "pause reminders" else "resume reminders") {
            if (medicine.active) {
                db.setActive(medicine.id, false)
                Reminders.cancelMedicine(this, medicine.id)
                db.log("Family", "Medicine paused", medicine.name)
                toast("${medicine.name} paused")
            } else {
                db.setActive(medicine.id, true)
                db.ensureTodayDoses()
                Reminders.scheduleNext(this, medicine)
                db.log("Family", "Medicine resumed", medicine.name)
                toast("${medicine.name} resumed")
            }
            refreshCurrentTab()
        }
    }
    actions.addView(
        toggle,
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(6)
        }
    )

    val remove = button("Remove", BtnKind.DANGER, small = true)
    remove.setOnClickListener {
        withGuardian("remove a medicine") {
            MaterialAlertDialogBuilder(this)
                .setTitle("Remove ${medicine.name}?")
                .setMessage(
                    "Reminders stop, but the history of doses you already took is kept."
                )
                .setNegativeButton("Keep", null)
                .setPositiveButton("Remove") { _, _ ->
                    db.archiveMedicine(medicine.id)
                    Reminders.cancelMedicine(this, medicine.id)
                    db.log("Family", "Medicine removed", medicine.name)
                    toast("${medicine.name} removed")
                    refreshCurrentTab()
                }
                .show()
        }
    }
    actions.addView(
        remove,
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(6)
        }
    )

    body.addView(
        actions,
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) }
    )
    card.addView(body)
    return card
}
