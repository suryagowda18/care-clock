package com.careclock.app

import android.view.Gravity
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner

internal fun MainActivity.buildHistoryTab() {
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

    content.addView(label("Medicine history", 22f, R.color.ink, true))
    content.addView(
        label("Every dose that was taken, skipped or missed.", 12f, R.color.muted),
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) }
    )

    val filterCard = content.addCard(padH = 14, padV = 12)
    val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val statuses = listOf(
        null to "All",
        "taken" to "Taken",
        "skipped" to "Skipped",
        "missed" to "Missed"
    )
    for ((key, title) in statuses) {
        val chip = filterChip(title, historyStatus == key) {
            historyStatus = key
            buildHistoryTab()
        }
        chipRow.addView(
            chip,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(6) }
        )
    }
    filterCard.addView(chipRow)

    val spinnerRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val rangeColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    rangeColumn.addView(label("PERIOD", 9f, R.color.muted, true))
    val rangeValues = listOf("Today", "Last 7 days", "Last 30 days", "All time")
    val rangeSpinner = Spinner(this).apply {
        adapter = ArrayAdapter(
            context, android.R.layout.simple_spinner_item, rangeValues
        ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        setSelection(historyRange.coerceIn(0, 3))
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?, view: android.view.View?, position: Int, id: Long
            ) {
                if (historyRange != position) {
                    historyRange = position
                    buildHistoryTab()
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }
    rangeColumn.addView(rangeSpinner)
    spinnerRow.addView(
        rangeColumn,
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    )

    val medicineColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    medicineColumn.addView(label("MEDICINE", 9f, R.color.muted, true))
    val medicines = db.medicines(includeArchived = true)
    val choices = mutableListOf<Pair<String, Long?>>()
    choices.add("All medicines" to null)
    for (medicine in medicines) {
        val duplicateCount = medicines.count { it.name == medicine.name }
        val title = if (duplicateCount > 1) "${medicine.name} (#${medicine.id})" else medicine.name
        choices.add(title to medicine.id)
    }
    var selectedIndex = choices.indexOfFirst { it.second == historyMedicineId }
    if (selectedIndex < 0) {
        selectedIndex = 0
        historyMedicineId = null
    }
    val medicineSpinner = Spinner(this).apply {
        adapter = ArrayAdapter(
            context, android.R.layout.simple_spinner_item, choices.map { it.first }
        ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        setSelection(selectedIndex)
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?, view: android.view.View?, position: Int, id: Long
            ) {
                val chosen = choices[position].second
                if (chosen != historyMedicineId) {
                    historyMedicineId = chosen
                    buildHistoryTab()
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }
    medicineColumn.addView(medicineSpinner)
    spinnerRow.addView(
        medicineColumn,
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(12)
        }
    )
    filterCard.addView(
        spinnerRow,
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4) }
    )

    val todayStart = TimeUtil.todayStart()
    val day = 24L * 60 * 60 * 1000
    val start: Long?
    val end: Long?
    when (historyRange) {
        0 -> { start = todayStart; end = todayStart + day }
        1 -> { start = todayStart - 6 * day; end = todayStart + day }
        2 -> { start = todayStart - 29 * day; end = todayStart + day }
        else -> { start = null; end = null }
    }

    val rows = db.history(start, end, historyStatus, historyMedicineId)
    val takenCount = rows.count { it.status == "taken" }
    content.addView(
        label(
            if (rows.isEmpty()) "No records found"
            else "${rows.size} record${if (rows.size == 1) "" else "s"}  \u00b7  $takenCount taken",
            10f, R.color.muted, true
        ),
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4); bottomMargin = dp(8) }
    )

    if (rows.isEmpty()) {
        val empty = content.addCard(padH = 18, padV = 18)
        empty.addView(label("Nothing here yet", 16f, R.color.ink, true))
        empty.addView(
            label(
                "Try a longer period, or take a medicine from the home page and it will " +
                    "appear here with the exact time.",
                12f, R.color.muted
            )
        )
        val reset = button("Show everything", BtnKind.SECONDARY)
        reset.setOnClickListener {
            historyStatus = null
            historyRange = 3
            historyMedicineId = null
            buildHistoryTab()
        }
        empty.addView(
            reset,
            LinearLayout.LayoutParams(dp(180), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10)
            }
        )
        return
    }

    for (row in rows.take(150)) {
        content.addView(
            historyRow(row),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        )
    }
    if (rows.size > 150) {
        content.addView(
            label(
                "Showing the latest 150 records. Narrow the period to see older ones.",
                10f, R.color.muted
            ),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        )
    }
}

private fun MainActivity.historyRow(dose: Dose): android.view.View {
    val card = card()
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
    }
    val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    left.addView(label(TimeUtil.shortDate(dose.dueMillis), 12f, R.color.ink, true))
    left.addView(label(TimeUtil.timeOnly(dose.dueMillis), 11f, R.color.muted))
    row.addView(left, LinearLayout.LayoutParams(dp(88), ViewGroup.LayoutParams.WRAP_CONTENT))

    val middle = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    middle.addView(label(dose.name, 14f, R.color.ink, true))
    middle.addView(
        label(
            "${TimeUtil.qty(dose.qty)} ${dose.unit}   \u00b7   ${Foods.label(dose.food)}",
            10f, R.color.muted
        )
    )
    if (dose.takenAt != null) {
        middle.addView(
            label("Taken at ${TimeUtil.timeOnly(dose.takenAt)}", 10f, R.color.ok, true)
        )
    } else if (dose.status == "skipped") {
        middle.addView(label("Skipped", 10f, R.color.muted))
    } else if (dose.status == "missed") {
        middle.addView(label("No record of this dose", 10f, R.color.bad))
    }
    row.addView(middle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    row.addView(statusChip(dose.status))

    card.addView(row)
    card.setOnClickListener { showDoseDialog(dose) }
    return card
}
