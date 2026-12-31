package com.tinyasrlive

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class SetupActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        column.addView(TextView(this).apply {
            text = "TinyVoiceIME setup"
            textSize = 26f
        })
        fun step(label: String, action: () -> Unit) {
            column.addView(Button(this).apply {
                text = label
                isAllCaps = false
                setOnClickListener { runCatching(action) }
            })
        }
        step("1. Allow the microphone") { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1) }
        step("2. Choose a language and download it") { startActivity(Intent(this, MainActivity::class.java)) }
        step("3. Enable TinyVoiceIME voice input") { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        step("4. Set as default speech service") { startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.WHITE)
            fitsSystemWindows = true
            addView(column)
        })
    }
}
