package org.bricetube.app

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

const val BG = 0xFF14141C.toInt()
const val ACCENT = 0xFF3D5AFE.toInt()
const val PANEL = 0xFF262633.toInt()
const val MUTED = 0xFFA0A0B0.toInt()

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

private fun Context.rounded(fill: Int, stroke: Int = 0) = GradientDrawable().apply {
    setColor(fill)
    cornerRadius = dp(6).toFloat()
    if (stroke != 0) setStroke(dp(2), stroke)
}

/** A background that clearly shows which control the remote has selected. */
fun Context.focusBackground() = StateListDrawable().apply {
    addState(intArrayOf(android.R.attr.state_focused), rounded(ACCENT, Color.WHITE))
    addState(intArrayOf(android.R.attr.state_pressed), rounded(ACCENT))
    addState(intArrayOf(), rounded(PANEL))
}

fun Context.tvButton(label: String, onClick: () -> Unit) = Button(this).apply {
    text = label
    isAllCaps = false
    setTextColor(Color.WHITE)
    textSize = 18f
    background = focusBackground()
    setPadding(dp(20), dp(10), dp(20), dp(10))
    minimumHeight = 0
    minHeight = 0
    isFocusable = true
    setOnClickListener { onClick() }
}

fun Context.tvField(hintText: String, password: Boolean = false) = EditText(this).apply {
    hint = hintText
    setHintTextColor(MUTED)
    setTextColor(Color.WHITE)
    textSize = 18f
    setSingleLine()
    background = focusBackground()
    setPadding(dp(16), dp(10), dp(16), dp(10))
    if (password) inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
}

fun Context.label(text: String, size: Float = 18f, color: Int = Color.WHITE) = TextView(this).apply {
    this.text = text
    textSize = size
    setTextColor(color)
}

fun Context.page(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setBackgroundColor(BG)
    setPadding(dp(48), dp(32), dp(48), dp(24))
    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
}

val selectorDrawable get() = ColorDrawable(0x663D5AFE)

/** Runs [work] off the main thread and then [done] on it, unless the screen has gone. */
fun <T> Activity.background(work: () -> T, done: (Result<T>) -> Unit) {
    Thread {
        val result = runCatching(work)
        runOnUiThread { if (!isFinishing && !isDestroyed) done(result) }
    }.start()
}
