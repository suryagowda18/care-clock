package com.careclock.app

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class MainActivity : AppCompatActivity() {

    internal lateinit var db: Db
    internal var unlocked: Boolean = false
    internal var currentTab: String = "home"

    internal lateinit var container: FrameLayout
    private lateinit var familyBadge: TextView
    private val navContainers = mutableMapOf<String, LinearLayout>()
    private val navIcons = mutableMapOf<String, TextView>()
    private val navLabels = mutableMapOf<String, TextView>()

    internal var clockLabel: TextView? = null
    internal var countdownLabel: TextView? = null
    internal var countdownTarget: Long = 0L

    // Filters remembered between tab switches.
    internal var historyStatus: String? = "taken"
    internal var historyRange: Int = 1
    internal var historyMedicineId: Long? = null

    private val tickerHandler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            clockLabel?.text = TimeUtil.clockWithSeconds(now)
            if (countdownTarget > 0L) {
                countdownLabel?.text = TimeUtil.countdown(countdownTarget, now)
            }
            tickerHandler.postDelayed(this, 1000)
        }
    }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (currentTab == "settings") refreshCurrentTab()
            if (!granted) toast("Notifications are off. Alarms cannot appear.")
        }

    private val dataReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshCurrentTab()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        db = Db.get(this)
        unlocked = !Prefs.familyEnabled(this)
        container = findViewById(R.id.content)
        familyBadge = findViewById(R.id.familyBadge)
        familyBadge.setOnClickListener { showTab("family") }

        setupNav()
        Notifications.ensureChannel(this)
        ensureNotificationPermission()
        showTab("home")
        tickerHandler.post(ticker)
    }

    private fun setupNav() {
        val specs = listOf(
            Triple("home", R.id.navHome, intArrayOf(R.id.navHomeIcon, R.id.navHomeLabel)),
            Triple("medicines", R.id.navMeds, intArrayOf(R.id.navMedsIcon, R.id.navMedsLabel)),
            Triple("history", R.id.navHistory, intArrayOf(R.id.navHistoryIcon, R.id.navHistoryLabel)),
            Triple("family", R.id.navFamily, intArrayOf(R.id.navFamilyIcon, R.id.navFamilyLabel)),
            Triple("settings", R.id.navSettings, intArrayOf(R.id.navSettingsIcon, R.id.navSettingsLabel))
        )
        for ((tab, containerId, ids) in specs) {
            val box = findViewById<LinearLayout>(containerId)
            box.setOnClickListener { showTab(tab) }
            navContainers[tab] = box
            navIcons[tab] = findViewById(ids[0])
            navLabels[tab] = findViewById(ids[1])
        }
    }

    internal fun showTab(tab: String) {
        if (currentTab != tab) {
            clockLabel = null
            countdownLabel = null
            countdownTarget = 0L
        }
        currentTab = tab
        for ((name, box) in navContainers) {
            val selected = name == tab
            box.isSelected = selected
            navLabels[name]?.setTextColor(color(if (selected) R.color.accent else R.color.muted))
            navLabels[name]?.setTypeface(
                null,
                if (selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
            )
            navIcons[name]?.alpha = if (selected) 1f else 0.6f
        }
        container.removeAllViews()
        when (tab) {
            "home" -> buildHome()
            "medicines" -> buildMedicinesTab()
            "history" -> buildHistoryTab()
            "family" -> buildFamilyTab()
            "settings" -> buildSettingsTab()
        }
        updateFamilyBadge()
    }

    internal fun refreshCurrentTab() {
        prepare()
        showTab(currentTab)
    }

    private fun prepare() {
        db.ensureTodayDoses()
        db.expireOverdue(Prefs.graceMinutes(this))
    }

    override fun onResume() {
        super.onResume()
        prepare()
        Reminders.scheduleAll(this)
        refreshCurrentTab()
    }

    override fun onStart() {
        super.onStart()
        try {
            ContextCompat.registerReceiver(
                this,
                dataReceiver,
                IntentFilter(ACTION_DATA_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (_: Exception) {
        }
    }

    override fun onStop() {
        try {
            unregisterReceiver(dataReceiver)
        } catch (_: Exception) {
        }
        super.onStop()
    }

    override fun onDestroy() {
        tickerHandler.removeCallbacks(ticker)
        super.onDestroy()
    }

    @Deprecated("Back navigation")
    override fun onBackPressed() {
        if (currentTab != "home") {
            showTab("home")
        } else {
            super.onBackPressed()
        }
    }

    // ---------------------------------------------------------------- badge
    internal fun updateFamilyBadge() {
        val text = when {
            !Prefs.familyEnabled(this) -> "Family: off"
            unlocked -> "Family: unlocked"
            else -> "Family: locked"
        }
        familyBadge.text = text
        familyBadge.setTextColor(
            color(
                when {
                    !Prefs.familyEnabled(this) -> R.color.muted
                    unlocked -> R.color.warn_bg
                    else -> R.color.ok_bg
                }
            )
        )
    }

    // ---------------------------------------------------------------- home
    private fun buildHome() {
        clockLabel = null
        countdownLabel = null
        countdownTarget = 0L
        val now = System.currentTimeMillis()

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        scroll.addView(content)
        container.addView(scroll)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val headerText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        headerText.addView(label(TimeUtil.greeting(), 20f, R.color.ink, true))
        headerText.addView(label(TimeUtil.date(), 12f, R.color.muted))
        header.addView(headerText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val addButton = button("+ Add medicine", BtnKind.PRIMARY, small = true)
        addButton.setOnClickListener { openAddMedicine() }
        header.addView(addButton)
        content.addView(
            header,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        )

        // Clock + progress card
        val clockCard = content.addCard(padH = 18, padV = 16)
        clockCard.addView(label("RIGHT NOW", 9f, R.color.accent, true))
        val clock = label(TimeUtil.clockWithSeconds(now), 36f, R.color.ink, true)
        clockCard.addView(clock)
        clockLabel = clock

        val counts = db.todayCounts()
        val total = counts.values.sum()
        val taken = counts["taken"] ?: 0
        val pending = counts["pending"] ?: 0
        val missed = counts["missed"] ?: 0
        clockCard.addView(
            label(
                if (total == 0) "No medicines scheduled today" else "$taken of $total doses taken today",
                12f, R.color.muted
            )
        )
        if (total > 0) {
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = total
                progress = taken
                progressTintList = ColorStateList.valueOf(color(R.color.accent))
                progressBackgroundTintList = ColorStateList.valueOf(color(R.color.line))
            }
            clockCard.addView(
                bar,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(8)
                ).apply { topMargin = dp(10) }
            )
            val chips = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            if (pending > 0) {
                val chip = statusChip("pending").apply { text = "$pending waiting" }
                chips.addView(chip)
            }
            if (missed > 0) {
                val chip = statusChip("missed").apply { text = "$missed missed" }
                chips.addView(
                    chip,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { leftMargin = dp(6) }
                )
            }
            if (chips.childCount > 0) {
                clockCard.addView(
                    chips,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(10) }
                )
            }
        }

        // Next dose
        val next = db.nextDose()
        if (next == null) {
            val done = content.addCard()
            done.addView(label("\u2705  All done for today", 18f, R.color.ink, true))
            done.addView(
                label(
                    "No more doses are waiting. New reminders will appear tomorrow.",
                    12f, R.color.muted
                )
            )
        } else {
            val target = (next.snoozeUntil ?: 0L).takeIf { it > now } ?: next.dueMillis
            val card = content.addCard(padH = 16, padV = 16)
            card.addView(label("NEXT DOSE", 9f, R.color.accent, true))

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val photo = PhotoStore.load(next.photo, 240)
            if (photo != null) {
                val image = roundedImage(76)
                image.setImageBitmap(photo)
                row.addView(
                    image,
                    LinearLayout.LayoutParams(dp(76), dp(76)).apply { rightMargin = dp(14) }
                )
            } else {
                val icon = pillPlaceholder(64)
                row.addView(
                    icon,
                    LinearLayout.LayoutParams(dp(64), dp(64)).apply { rightMargin = dp(14) }
                )
            }
            val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            column.addView(label(next.name, 20f, R.color.ink, true))
            column.addView(
                label(
                    "${TimeUtil.qty(next.qty)} ${next.unit}   \u00b7   ${Foods.label(next.food)}",
                    12f, R.color.muted
                )
            )
            val snoozed = (next.snoozeUntil ?: 0L) > now
            column.addView(
                label(
                    if (snoozed) "Snoozed until ${TimeUtil.timeOnly(next.snoozeUntil!!)}"
                    else "Scheduled ${TimeUtil.dueLabel(next.dueMillis)}",
                    12f, R.color.muted
                )
            )
            val countdown = label(TimeUtil.countdown(target, now), 15f, R.color.accent, true)
            column.addView(countdown)
            countdownTarget = target
            countdownLabel = countdown
            row.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(row)

            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val takenButton = button("I took it", BtnKind.SUCCESS)
            takenButton.setOnClickListener { markTaken(next) }
            actions.addView(
                takenButton,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f)
            )
            val snoozeButton = button(
                "Snooze ${Prefs.snoozeMinutes(this)} min", BtnKind.WARN
            )
            snoozeButton.setOnClickListener { snoozeDose(next) }
            actions.addView(
                snoozeButton,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.6f).apply {
                    leftMargin = dp(8)
                }
            )
            card.addView(
                actions,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(14) }
            )
        }

        content.addView(
            label("Today's medicines", 15f, R.color.ink, true),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6); bottomMargin = dp(8) }
        )

        val doses = db.todayDoses()
        if (doses.isEmpty()) {
            val empty = content.addCard()
            empty.addView(label("Nothing scheduled yet", 16f, R.color.ink, true))
            empty.addView(
                label(
                    "Add the first medicine and Care Clock will remind you at the right time.",
                    12f, R.color.muted
                )
            )
            val cta = button("Add medicine", BtnKind.PRIMARY)
            cta.setOnClickListener { openAddMedicine() }
            empty.addView(
                cta,
                LinearLayout.LayoutParams(dp(170), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(10)
                }
            )
        } else {
            for (dose in doses) {
                content.addView(
                    doseRow(dose),
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                )
            }
        }
    }

    private fun doseRow(dose: Dose): MaterialCardView {
        val card = card()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val timeColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        timeColumn.addView(label(TimeUtil.timeOnly(dose.dueMillis), 16f, R.color.ink, true))
        timeColumn.addView(
            label(
                if (TimeUtil.dayKey(dose.dueMillis) == TimeUtil.dayKey()) "Today"
                else TimeUtil.shortDate(dose.dueMillis),
                9f, R.color.muted
            )
        )
        row.addView(
            timeColumn,
            LinearLayout.LayoutParams(dp(76), ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val middle = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        middle.addView(label(dose.name, 15f, R.color.ink, true))
        middle.addView(
            label(
                "${TimeUtil.qty(dose.qty)} ${dose.unit}   \u00b7   ${Foods.label(dose.food)}",
                11f, R.color.muted
            )
        )
        if (dose.status == "pending" && dose.snoozeUntil != null &&
            dose.snoozeUntil > System.currentTimeMillis()
        ) {
            middle.addView(
                label("Snoozed until ${TimeUtil.timeOnly(dose.snoozeUntil)}", 11f, R.color.warn, true)
            )
        }
        row.addView(middle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(statusChip(dose.status))

        card.addView(row)
        card.setOnClickListener { showDoseDialog(dose) }
        return card
    }

    // ---------------------------------------------------------------- dialogs
    internal fun showDoseDialog(dose: Dose) {
        val view = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        val photo = PhotoStore.load(dose.photo, 700)
        if (photo != null) {
            val image = ImageView(this).apply {
                setImageBitmap(photo)
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            view.addView(
                image,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(170)
                ).apply { bottomMargin = dp(12) }
            )
        }
        view.addView(label(dose.name, 20f, R.color.ink, true))
        view.addView(
            label(
                "${TimeUtil.qty(dose.qty)} ${dose.unit}   \u00b7   ${Foods.label(dose.food)}",
                13f, R.color.muted
            ),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        )
        view.addView(
            label("Scheduled ${TimeUtil.dueLabel(dose.dueMillis)}", 12f, R.color.muted),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        )
        if (dose.takenAt != null) {
            view.addView(
                label("Taken at ${TimeUtil.dateTime(dose.takenAt)}", 12f, R.color.ok, true),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) }
            )
        }
        if (dose.note.isNotBlank()) {
            view.addView(
                label(dose.note, 12f, R.color.muted),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            )
        }

        val builder = MaterialAlertDialogBuilder(this)
            .setView(view)
            .setNegativeButton("Close", null)
        val dialog = builder.create()

        if (dose.status == "pending") {
            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val taken = button("I took it", BtnKind.SUCCESS, small = true)
            taken.setOnClickListener { dialog.dismiss(); markTaken(dose) }
            actions.addView(
                taken,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            val snooze = button("Snooze", BtnKind.WARN, small = true)
            snooze.setOnClickListener { dialog.dismiss(); snoozeDose(dose) }
            actions.addView(
                snooze,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    leftMargin = dp(8)
                }
            )
            val skip = button("Skip", BtnKind.DANGER, small = true)
            skip.setOnClickListener { dialog.dismiss(); skipDose(dose) }
            actions.addView(
                skip,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f).apply {
                    leftMargin = dp(8)
                }
            )
            view.addView(
                actions,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(16) }
            )
        }
        dialog.show()
    }

    // ---------------------------------------------------------------- dose actions
    internal fun markTaken(dose: Dose) {
        db.markTaken(dose.id)
        db.log(
            "User", "Medicine taken",
            "${dose.name} \u00b7 ${TimeUtil.qty(dose.qty)} ${dose.unit}"
        )
        Notifications.cancel(this, dose.id)
        Reminders.cancelSnooze(this, dose.medicineId)
        toast("${dose.name} marked as taken")
        refreshCurrentTab()
    }

    internal fun snoozeDose(dose: Dose) {
        val until = Reminders.scheduleSnooze(this, dose, Prefs.snoozeMinutes(this))
        db.log("User", "Dose snoozed", "${dose.name} until ${TimeUtil.timeOnly(until)}")
        Notifications.cancel(this, dose.id)
        toast("Reminder in ${Prefs.snoozeMinutes(this)} minutes")
        refreshCurrentTab()
    }

    internal fun skipDose(dose: Dose) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Skip ${dose.name}?")
            .setMessage("This dose will not be reminded again today.")
            .setNegativeButton("Keep", null)
            .setPositiveButton("Skip dose") { _, _ ->
                db.markSkipped(dose.id)
                db.log("User", "Dose skipped", dose.name)
                Notifications.cancel(this, dose.id)
                Reminders.cancelSnooze(this, dose.medicineId)
                toast("Dose skipped")
                refreshCurrentTab()
            }
            .show()
    }

    // ---------------------------------------------------------------- navigation
    internal fun openAddMedicine() {
        withGuardian("add a medicine") {
            startActivity(Intent(this, AddMedicineActivity::class.java))
        }
    }

    internal fun openEditMedicine(medicine: Medicine) {
        withGuardian("edit a medicine") {
            startActivity(
                Intent(this, AddMedicineActivity::class.java)
                    .putExtra(EXTRA_MEDICINE_ID, medicine.id)
            )
        }
    }

    // ---------------------------------------------------------------- guardianship
    internal fun withGuardian(
        actionLabel: String,
        onDenied: (() -> Unit)? = null,
        onAllowed: () -> Unit
    ) {
        if (!Prefs.familyEnabled(this) || unlocked) {
            onAllowed()
            return
        }
        val input = pinInput("Family PIN")
        val wrapper = FrameLayout(this).apply {
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Family PIN needed")
            .setMessage("Enter the family PIN to $actionLabel.")
            .setView(wrapper)
            .setNegativeButton("Cancel") { _, _ -> onDenied?.invoke() }
            .setPositiveButton("Unlock") { _, _ ->
                if (Prefs.checkPin(this, input.text.toString())) {
                    unlocked = true
                    updateFamilyBadge()
                    onAllowed()
                } else {
                    toast("That PIN is not correct")
                    onDenied?.invoke()
                }
            }
            .show()
    }

    internal fun setPinFlow(onDone: ((Boolean) -> Unit)? = null) {
        val first = pinInput("New PIN (4-8 digits)")
        val firstWrapper = FrameLayout(this).apply {
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(first)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Set family PIN")
            .setMessage("Choose a 4 to 8 digit PIN and keep it somewhere safe.")
            .setView(firstWrapper)
            .setNegativeButton("Cancel") { _, _ -> onDone?.invoke(false) }
            .setPositiveButton("Next") { _, _ ->
                val pin = first.text.toString()
                if (!Prefs.validPin(pin)) {
                    toast("PIN must be 4 to 8 digits")
                    onDone?.invoke(false)
                    return@setPositiveButton
                }
                val second = pinInput("Repeat PIN")
                val secondWrapper = FrameLayout(this).apply {
                    setPadding(dp(24), dp(8), dp(24), 0)
                    addView(second)
                }
                MaterialAlertDialogBuilder(this)
                    .setTitle("Confirm PIN")
                    .setView(secondWrapper)
                    .setCancelable(false)
                    .setNegativeButton("Cancel") { _, _ -> onDone?.invoke(false) }
                    .setPositiveButton("Save") { _, _ ->
                        if (second.text.toString() != pin) {
                            toast("The PINs do not match")
                            onDone?.invoke(false)
                        } else {
                            Prefs.setPin(this, pin)
                            db.log("Family", "Family PIN set", "")
                            toast("Family PIN saved")
                            onDone?.invoke(true)
                        }
                    }
                    .show()
            }
            .show()
    }

    private fun pinInput(hintText: String): EditText = EditText(this).apply {
        hint = hintText
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        setSingleLine()
        textSize = 18f
    }

    // ---------------------------------------------------------------- permissions & settings helpers
    internal fun notificationPermissionGranted(): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return ContextCompat.checkSelfPermission(
            this, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    internal fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !notificationPermissionGranted()) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    internal fun openNotificationSettings() {
        if (Build.VERSION.SDK_INT >= 26) {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            )
        } else {
            ensureNotificationPermission()
        }
    }

    internal fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                        .setData(Uri.parse("package:$packageName"))
                )
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
    }

    internal fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }
}
