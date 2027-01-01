package com.tinyasrlive

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Spinner

/** AMOLED colors and rounded controls. The accent follows the Android wallpaper colors. */
internal object Ui {
    val SURFACE = Color.rgb(22, 22, 26)
    val TEXT = Color.rgb(240, 240, 245)
    val MUTED = Color.rgb(150, 150, 160)

    fun accent(context: Context): Int =
        if (Build.VERSION.SDK_INT >= 31) context.getColor(android.R.color.system_accent1_200)
        else Color.rgb(140, 180, 255)

    fun dp(view: Context, value: Int) = (value * view.resources.displayMetrics.density).toInt()

    fun round(context: Context, color: Int): Drawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(context, 24).toFloat()
    }

    fun button(button: Button, filled: Boolean) {
        val c = button.context
        val shape = StateListDrawable().apply {
            addState(intArrayOf(-android.R.attr.state_enabled), round(c, Color.rgb(14, 14, 16)))
            addState(intArrayOf(), round(c, if (filled) accent(c) else SURFACE))
        }
        val margin = dp(c, 4)
        button.background = RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), shape, null)
        button.stateListAnimator = null
        button.isAllCaps = false
        button.setTextColor(ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(Color.DKGRAY, if (filled) Color.BLACK else TEXT)
        ))
        button.minHeight = dp(c, 42)
        button.minimumHeight = dp(c, 42)
        button.minWidth = 0
        button.minimumWidth = 0
        button.setPadding(margin * 3, margin, margin * 3, margin)
        (button.layoutParams as? ViewGroup.MarginLayoutParams)?.setMargins(margin, margin, margin, margin)
    }

    fun style(view: View) {
        if (view is Button) {
            button(view, false)
            // Buttons side by side are narrow: keep each word on one line.
            if ((view.parent as? LinearLayout)?.orientation == LinearLayout.HORIZONTAL) {
                view.maxLines = 1
                view.textSize = 15f
                view.setPadding(dp(view.context, 4), view.paddingTop, dp(view.context, 4), view.paddingBottom)
            }
        } else if (view is Spinner) {
            view.background = round(view.context, SURFACE)
            view.setPopupBackgroundDrawable(round(view.context, SURFACE))
            view.minimumHeight = dp(view.context, 52)
        } else if (view is ViewGroup) {
            for (i in 0 until view.childCount) style(view.getChildAt(i))
        }
    }

    /** The languages whose files are on the phone. */
    fun downloaded(context: Context): List<Language> {
        val gpu = context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("gpu", true)
        val root = Models.root(context)
        return Models.languages(context).filter { Models.ready(root, it.pack, gpu) }
    }
}
