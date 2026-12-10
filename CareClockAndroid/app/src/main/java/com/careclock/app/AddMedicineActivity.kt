package com.careclock.app

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.TextView
import android.widget.TimePicker
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

class AddMedicineActivity : AppCompatActivity() {

    private var step = 1
    private var editingId = -1L
    private var name = ""
    private var note = ""
    private var hour = 8
    private var minute = 0
    private var quantity = 1.0
    private var unit = "tablet"
    private var food = "before"
    private var photoPath: String? = null
    private var originalPhoto: String? = null
    private var collectStep: (() -> Boolean)? = null

    private val unitOptions = mutableListOf(
        "tablet", "capsule", "ml", "drops", "puff", "sachet", "injection", "spoon"
    )

    private lateinit var stepTitle: TextView
    private lateinit var stepSubtitle: TextView
    private lateinit var stepContent: LinearLayout
    private lateinit var stepCounter: TextView
    private lateinit var stepProgress: ProgressBar
    private lateinit var backButton: MaterialButton
    private lateinit var nextButton: MaterialButton
    private lateinit var headerTitle: TextView
    private lateinit var cancelText: TextView

    private val photoPicker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri == null || isFinishing || isDestroyed) return@registerForActivityResult
            val copied = PhotoStore.copyFromUri(this, uri)
            if (copied == null) {
                toast("That photo could not be read")
            } else {
                if (photoPath != null && photoPath != originalPhoto) {
                    PhotoStore.delete(photoPath)
                }
                photoPath = copied
                renderStep()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add_medicine)

        stepTitle = findViewById(R.id.stepTitle)
        stepSubtitle = findViewById(R.id.stepSubtitle)
        stepContent = findViewById(R.id.stepContent)
        stepCounter = findViewById(R.id.stepCounter)
        stepProgress = findViewById(R.id.stepProgress)
        backButton = findViewById(R.id.backButton)
        nextButton = findViewById(R.id.nextButton)
        headerTitle = findViewById(R.id.headerTitle)
        cancelText = findViewById(R.id.cancelText)

        editingId = intent.getLongExtra(EXTRA_MEDICINE_ID, -1L)
        if (editingId > 0L) {
            val medicine = Db.get(this).getMedicine(editingId)
            if (medicine == null) {
                toast("That medicine no longer exists")
                finish()
                return
            }
            name = medicine.name
            note = medicine.note
            hour = medicine.hour
            minute = medicine.minute
            quantity = medicine.quantity
            unit = medicine.unit
            food = medicine.food
            photoPath = medicine.photo
            originalPhoto = medicine.photo
            if (unit !in unitOptions) unitOptions.add(unit)
            headerTitle.text = "Edit medicine"
        }

        backButton.setOnClickListener {
            if (step == 1) confirmCancel() else {
                step--
                renderStep()
            }
        }
        nextButton.setOnClickListener {
            val ok = collectStep?.invoke() ?: true
            if (!ok) return@setOnClickListener
            if (step < 5) {
                step++
                renderStep()
            } else {
                save()
            }
        }
        cancelText.setOnClickListener { confirmCancel() }

        renderStep()
    }

    @Deprecated("Back navigation")
    override fun onBackPressed() {
        confirmCancel()
    }

    private fun renderStep() {
        collectStep = null
        stepContent.removeAllViews()
        stepCounter.text = "Step $step of 5"
        stepProgress.progress = step
        backButton.text = if (step == 1) "Cancel" else "Back"
        nextButton.text = when {
            step < 5 -> "Next"
            editingId > 0 -> "Save changes"
            else -> "Save medicine"
        }
        when (step) {
            1 -> renderNameStep()
            2 -> renderTimeStep()
            3 -> renderQuantityStep()
            4 -> renderFoodStep()
            5 -> renderPhotoStep()
        }
    }

    // ---------------------------------------------------------------- step 1
    private fun renderNameStep() {
        stepTitle.text = "What is the medicine name?"
        stepSubtitle.text = "Use the name as it appears on the box, for example Metformin 500 mg."

        val (nameLayout, nameEdit) = field("Medicine name", name)
        stepContent.addView(nameLayout, fieldParams())
        nameEdit.requestFocus()

        val (noteLayout, noteEdit) = field(
            "Note (optional)", note, multiline = true
        )
        stepContent.addView(noteLayout, fieldParams(topMargin = 12))

        stepContent.addView(
            label(
                "A note like \u201ctake with a full glass of water\u201d will show with the reminder.",
                11f, R.color.muted
            ),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        )

        collectStep = {
            name = nameEdit.text.toString().trim()
            note = noteEdit.text.toString().trim()
            if (name.isEmpty()) {
                nameLayout.error = "Please enter the medicine name"
                false
            } else {
                nameLayout.error = null
                true
            }
        }
    }

    // ---------------------------------------------------------------- step 2
    private fun renderTimeStep() {
        stepTitle.text = "When should it ring?"
        stepSubtitle.text = "The alarm sounds every day at this time."

        val picker = TimePicker(this).apply {
            setIs24HourView(false)
            hour = this@AddMedicineActivity.hour
            minute = this@AddMedicineActivity.minute
        }
        stepContent.addView(
            picker,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val preview = label(
            "Every day at ${TimeUtil.timeText(hour, minute)}",
            15f, R.color.accent, true
        )
        stepContent.addView(
            preview,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        )
        picker.setOnTimeChangedListener { _, newHour, newMinute ->
            preview.text = "Every day at ${TimeUtil.timeText(newHour, newMinute)}"
        }

        collectStep = {
            hour = picker.hour
            minute = picker.minute
            true
        }
    }

    // ---------------------------------------------------------------- step 3
    private fun renderQuantityStep() {
        stepTitle.text = "How much do you take?"
        stepSubtitle.text = "Set the quantity for one dose and choose the unit."

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val minus = button("\u2212", BtnKind.GHOST)
        val plus = button("+", BtnKind.GHOST)
        val (qtyLayout, qtyEdit) = field("Quantity", TimeUtil.qty(quantity))
        qtyEdit.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        qtyEdit.setSelectAllOnFocus(true)

        fun bump(delta: Double) {
            val value = qtyEdit.text.toString().toDoubleOrNull() ?: quantity
            val next = (value + delta).coerceIn(0.5, 100.0)
            qtyEdit.setText(TimeUtil.qty(next))
            qtyEdit.setSelection(qtyEdit.text?.length ?: 0)
        }
        minus.setOnClickListener { bump(-1.0) }
        plus.setOnClickListener { bump(1.0) }

        row.addView(minus, LinearLayout.LayoutParams(dp(46), ViewGroup.LayoutParams.WRAP_CONTENT))
        row.addView(
            qtyLayout,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
                marginEnd = dp(8)
            }
        )
        row.addView(plus, LinearLayout.LayoutParams(dp(46), ViewGroup.LayoutParams.WRAP_CONTENT))
        stepContent.addView(row)

        stepContent.addView(
            label("UNIT", 9f, R.color.muted, true),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(18) }
        )
        val unitSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                context, android.R.layout.simple_spinner_item, unitOptions
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection(unitOptions.indexOf(unit).coerceAtLeast(0))
        }
        stepContent.addView(
            unitSpinner,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        chips.addView(label("Example: 1 tablet, 5 ml, 2 puffs", 11f, R.color.muted))
        stepContent.addView(
            chips,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        )

        collectStep = {
            val value = qtyEdit.text.toString().toDoubleOrNull()
            if (value == null || value <= 0.0) {
                qtyLayout.error = "Enter a quantity greater than zero"
                false
            } else {
                qtyLayout.error = null
                quantity = value
                unit = unitOptions[unitSpinner.selectedItemPosition]
                true
            }
        }
    }

    // ---------------------------------------------------------------- step 4
    private fun renderFoodStep() {
        stepTitle.text = "Before or after food?"
        stepSubtitle.text = "Choose the rule that your doctor or pharmacist gave you."

        val card = card()
        card.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        val group = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val radios = mutableListOf<RadioButton>()

        Foods.options.forEach { option ->
            val radio = RadioButton(this).apply {
                id = View.generateViewId()
                text = "${option.second}\n${option.third}"
                textSize = 14f
                setTextColor(color(R.color.ink))
                buttonTintList = ColorStateList(
                    arrayOf(
                        intArrayOf(android.R.attr.state_checked),
                        intArrayOf()
                    ),
                    intArrayOf(color(R.color.accent), color(R.color.muted))
                )
                setPadding(dp(6), dp(12), dp(6), dp(12))
                isChecked = food == option.first
            }
            group.addView(radio)
            radios.add(radio)
        }

        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(10))
        }
        wrap.addView(group)
        card.addView(wrap)
        stepContent.addView(card, fieldParams())

        collectStep = {
            val index = radios.indexOfFirst { it.id == group.checkedRadioButtonId }
            food = Foods.options[index.coerceAtLeast(0)].first
            true
        }
    }

    // ---------------------------------------------------------------- step 5
    private fun renderPhotoStep() {
        stepTitle.text = "Add a photo of the medicine"
        stepSubtitle.text = "A photo helps you pick the right box or bottle. This is optional."

        val frame = FrameLayout(this)
        frame.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(210)
        )
        frame.background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(color(R.color.line))
        }

        val image = ShapeableImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            scaleType = ImageView.ScaleType.CENTER_CROP
            shapeAppearanceModel = ShapeAppearanceModel.builder()
                .setAllCorners(CornerFamily.ROUNDED, dp(16).toFloat())
                .build()
        }
        val bitmap = PhotoStore.load(photoPath, 900)
        if (bitmap != null) {
            image.setImageBitmap(bitmap)
        } else {
            image.visibility = View.GONE
        }
        frame.addView(image)

        if (bitmap == null) {
            val placeholder = label("\uD83D\uDCF7  No photo yet", 14f, R.color.muted, true).apply {
                gravity = Gravity.CENTER
            }
            frame.addView(
                placeholder,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
        stepContent.addView(frame)

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val choose = button(if (bitmap == null) "Choose photo" else "Change photo", BtnKind.PRIMARY)
        choose.setOnClickListener { photoPicker.launch("image/*") }
        buttons.addView(choose, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val remove = button("Remove", BtnKind.SECONDARY)
        remove.isEnabled = photoPath != null
        remove.setOnClickListener {
            photoPath = null
            renderStep()
        }
        buttons.addView(
            remove,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
            }
        )
        stepContent.addView(
            buttons,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        )

        stepContent.addView(
            label(
                "Photos stay on this phone and are shown on the reminder screen.",
                11f, R.color.muted
            ),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        )

        collectStep = { true }
    }

    // ---------------------------------------------------------------- save
    private fun save() {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            step = 1
            renderStep()
            toast("Please enter the medicine name")
            return
        }
        val db = Db.get(this)
        val savedId: Long
        if (editingId > 0L) {
            db.updateMedicine(
                editingId, trimmed, hour, minute, quantity, unit, food, photoPath, note
            )
            if (originalPhoto != null && originalPhoto != photoPath) {
                PhotoStore.delete(originalPhoto)
            }
            db.log("Family", "Medicine updated", trimmed)
            savedId = editingId
        } else {
            savedId = db.addMedicine(
                trimmed, hour, minute, quantity, unit, food, photoPath, note
            )
            if (savedId <= 0L) {
                toast("Could not save the medicine")
                return
            }
            db.log("Family", "Medicine added", trimmed)
        }

        db.ensureTodayDoses()
        val saved = db.getMedicine(savedId)
        if (saved != null && saved.active) {
            Reminders.scheduleNext(this, saved)
        }

        toast(if (editingId > 0L) "Medicine updated" else "Medicine saved")
        finish()
    }

    private fun confirmCancel() {
        if (editingId < 0L && name.isBlank() && note.isBlank() && photoPath == null) {
            finish()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Discard changes?")
            .setMessage("Nothing will be saved.")
            .setNegativeButton("Keep editing", null)
            .setPositiveButton("Discard") { _, _ ->
                if (photoPath != null && photoPath != originalPhoto) {
                    PhotoStore.delete(photoPath)
                }
                finish()
            }
            .show()
    }

    // ---------------------------------------------------------------- helpers
    private fun field(
        hintText: String,
        value: String,
        multiline: Boolean = false
    ): Pair<TextInputLayout, TextInputEditText> {
        val layout = TextInputLayout(this).apply {
            hint = hintText
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_FILLED
            setBoxBackgroundColor(color(R.color.card))
            setBoxStrokeColor(color(R.color.accent))
            setBoxCornerRadii(
                dp(12).toFloat(), dp(12).toFloat(), dp(12).toFloat(), dp(12).toFloat()
            )
        }
        val edit = TextInputEditText(layout.context).apply {
            setText(value)
            textSize = 16f
            setTextColor(color(R.color.ink))
            if (multiline) {
                minLines = 3
                gravity = Gravity.TOP
                isSingleLine = false
            } else {
                setSingleLine()
            }
        }
        layout.addView(edit)
        return layout to edit
    }

    private fun fieldParams(topMargin: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { this.topMargin = dp(topMargin) }

    private fun toast(text: String) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show()
    }
}
