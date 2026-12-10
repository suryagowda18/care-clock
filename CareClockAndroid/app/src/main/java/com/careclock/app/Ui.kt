package com.careclock.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.ShapeAppearanceModel

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

fun Context.color(res: Int): Int = ContextCompat.getColor(this, res)

fun Context.label(
    text: String,
    size: Float = 14f,
    colorRes: Int = R.color.ink,
    bold: Boolean = false
): TextView = TextView(this).apply {
    this.text = text
    textSize = size
    setTextColor(color(colorRes))
    if (bold) setTypeface(typeface, Typeface.BOLD)
    includeFontPadding = false
}

enum class BtnKind { PRIMARY, SECONDARY, GHOST, DANGER, SUCCESS, WARN }

fun Context.button(text: String, kind: BtnKind = BtnKind.PRIMARY, small: Boolean = false): MaterialButton {
    val button = MaterialButton(this)
    button.text = text
    button.isAllCaps = false
    button.letterSpacing = 0f
    button.textSize = if (small) 12f else 14f
    button.minHeight = dp(if (small) 38 else 46)
    button.minWidth = 0
    button.insetTop = 0
    button.insetBottom = 0
    button.stateListAnimator = null
    button.cornerRadius = dp(12)
    when (kind) {
        BtnKind.PRIMARY -> {
            button.backgroundTintList = ColorStateList.valueOf(color(R.color.accent))
            button.setTextColor(color(R.color.card))
        }
        BtnKind.SECONDARY -> {
            button.backgroundTintList = ColorStateList.valueOf(color(R.color.info_bg))
            button.setTextColor(color(R.color.accent_dark))
        }
        BtnKind.GHOST -> {
            button.backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
            button.setTextColor(color(R.color.accent))
            button.strokeWidth = dp(1)
            button.strokeColor = ContextCompat.getColorStateList(this, R.color.accent)
        }
        BtnKind.DANGER -> {
            button.backgroundTintList = ColorStateList.valueOf(color(R.color.bad_bg))
            button.setTextColor(color(R.color.bad))
        }
        BtnKind.SUCCESS -> {
            button.backgroundTintList = ColorStateList.valueOf(color(R.color.ok))
            button.setTextColor(color(R.color.card))
        }
        BtnKind.WARN -> {
            button.backgroundTintList = ColorStateList.valueOf(color(R.color.warn))
            button.setTextColor(color(R.color.card))
        }
    }
    return button
}

fun Context.card(): MaterialCardView = MaterialCardView(this).apply {
    radius = dp(16).toFloat()
    cardElevation = dp(2).toFloat()
    setCardBackgroundColor(color(R.color.card))
    strokeWidth = 0
}

fun LinearLayout.addCard(
    padH: Int = 16,
    padV: Int = 14,
    topMargin: Int = 0,
    bottomMargin: Int = 12
): LinearLayout {
    val card = context.card()
    card.layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply {
        this.topMargin = context.dp(topMargin)
        this.bottomMargin = context.dp(bottomMargin)
    }
    val inner = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.dp(padH), context.dp(padV), context.dp(padH), context.dp(padV))
    }
    card.addView(inner)
    addView(card)
    return inner
}

fun Context.statusChip(status: String): TextView {
    val backgroundRes: Int
    val textRes: Int
    val text: String
    when (status) {
        "taken" -> { backgroundRes = R.color.ok_bg; textRes = R.color.ok; text = "Taken" }
        "skipped" -> { backgroundRes = R.color.bg; textRes = R.color.muted; text = "Skipped" }
        "missed" -> { backgroundRes = R.color.bad_bg; textRes = R.color.bad; text = "Missed" }
        else -> { backgroundRes = R.color.warn_bg; textRes = R.color.warn; text = "Due" }
    }
    return TextView(this).apply {
        this.text = text
        textSize = 10f
        setTextColor(color(textRes))
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        setPadding(dp(9), dp(4), dp(9), dp(4))
        background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(color(backgroundRes))
        }
    }
}

fun Context.filterChip(text: String, selected: Boolean, onClick: () -> Unit): TextView {
    return TextView(this).apply {
        this.text = text
        textSize = 12f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(color(if (selected) R.color.card else R.color.muted))
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(8), dp(14), dp(8))
        background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(color(if (selected) R.color.accent else R.color.card))
            if (!selected) setStroke(dp(1), color(R.color.line))
        }
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }
}

fun Context.roundedImage(size: Int, radius: Int = 12): ShapeableImageView {
    return ShapeableImageView(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        scaleType = ImageView.ScaleType.CENTER_CROP
        shapeAppearanceModel = ShapeAppearanceModel.builder()
            .setAllCorners(CornerFamily.ROUNDED, dp(radius).toFloat())
            .build()
        setBackgroundColor(color(R.color.line))
    }
}

fun Context.divider(): android.view.View = android.view.View(this).apply {
    layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(1)
    ).apply { topMargin = dp(10); bottomMargin = dp(10) }
    setBackgroundColor(color(R.color.line))
}

fun Context.pillPlaceholder(size: Int): TextView = TextView(this).apply {
    text = "\uD83D\uDC8A"
    textSize = (size * 0.42f)
    gravity = Gravity.CENTER
    layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    background = GradientDrawable().apply {
        cornerRadius = dp(12).toFloat()
        setColor(color(R.color.info_bg))
    }
}
