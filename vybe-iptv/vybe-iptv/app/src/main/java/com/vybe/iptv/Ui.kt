package com.vybe.iptv

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.TextView

/** Style VYBE : fond noir, accent vert citron. */
object Ui {
    val BG = Color.parseColor("#0B0B0B")
    val CARD = Color.parseColor("#181818")
    val LIME = Color.parseColor("#C6FF00")
    val CORAL = Color.parseColor("#FF6B5E")
    val GREY = Color.parseColor("#8A8A8A")

    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    fun box(c: Context, fill: Int, stroke: Int = Color.TRANSPARENT) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(c, 14).toFloat()
        setStroke(dp(c, 2), stroke)
    }

    /** Le contour citron montre où se trouve la télécommande. */
    fun selectable(c: Context) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), box(c, CARD, LIME))
        addState(intArrayOf(android.R.attr.state_pressed), box(c, CARD, LIME))
        addState(intArrayOf(android.R.attr.state_selected), box(c, CARD, LIME))
        addState(intArrayOf(), box(c, CARD))
    }

    fun text(c: Context, value: String, size: Float, color: Int = Color.WHITE) = TextView(c).apply {
        text = value
        textSize = size
        setTextColor(color)
    }

    fun button(c: Context, label: String, action: () -> Unit) = Button(c).apply {
        text = label
        isAllCaps = false
        setTextColor(Color.WHITE)
        background = selectable(c)
        stateListAnimator = null
        setPadding(dp(c, 18), dp(c, 8), dp(c, 18), dp(c, 8))
        setOnClickListener { action() }
    }

    fun field(c: Context, label: String, value: String = "", secret: Boolean = false) = EditText(c).apply {
        hint = label
        setText(value)
        setSingleLine()
        inputType = InputType.TYPE_CLASS_TEXT or
            if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_VARIATION_URI
        setTextColor(Color.WHITE)
        setHintTextColor(GREY)
        background = selectable(c)
        setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10))
    }
}
