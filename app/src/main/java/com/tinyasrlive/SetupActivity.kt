package com.tinyasrlive

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class SetupActivity : Activity() {
    override fun onResume() {
        super.onResume()
        draw()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<String>, results: IntArray) = draw()

    private fun draw() {
        val pad = Ui.dp(this, 20)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
        }
        column.addView(TextView(this).apply {
            text = "TinyVoiceIME"
            textSize = 32f
            setTextColor(Ui.accent(this@SetupActivity))
        })
        column.addView(TextView(this).apply {
            text = "Offline voice typing. Hold, speak, release."
            textSize = 16f
            setTextColor(Ui.MUTED)
            setPadding(0, 0, 0, pad)
        })
        fun step(title: String, done: Boolean, action: () -> Unit) {
            val button = Button(this).apply {
                text = (if (done) "\u2713  " else "\u25CB  ") + title
                textSize = 17f
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setOnClickListener { runCatching(action) }
            }
            column.addView(button, LinearLayout.LayoutParams(-1, Ui.dp(this, 68)))
            Ui.button(button, false)
        }
        val manager = getSystemService(InputMethodManager::class.java)
        step("Allow the microphone", checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        }
        step("Download languages", Ui.downloaded(this).isNotEmpty()) {
            startActivity(Intent(this, MainActivity::class.java))
        }
        step("Enable voice input", manager.enabledInputMethodList.any { it.packageName == packageName }) {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        step("Default speech service", false) { startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            fitsSystemWindows = true
            addView(column)
        })
    }
}
