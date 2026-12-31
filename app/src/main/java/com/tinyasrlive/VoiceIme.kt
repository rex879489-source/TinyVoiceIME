package com.tinyasrlive

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

/** A voice-only input method with hold to talk. */
class VoiceIme : InputMethodService() {
    private var session: Dictation? = null
    private var status: TextView? = null
    private var orb: OrbView? = null
    private var chips: LinearLayout? = null
    private var prefix = ""
    private val settings by lazy { getSharedPreferences("settings", Context.MODE_PRIVATE) }

    override fun onEvaluateFullscreenMode() = false

    override fun onCreateInputView(): View {
        val pad = Ui.dp(this, 6)
        @Suppress("DEPRECATION")
        window?.window?.navigationBarColor = Color.BLACK
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(pad, pad, pad, pad)
            setOnApplyWindowInsetsListener { v, w ->
                @Suppress("DEPRECATION")
                v.setPadding(pad, pad, pad, pad + w.systemWindowInsetBottom)
                w
            }
        }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        status = TextView(this).apply {
            textSize = 15f
            setTextColor(Ui.MUTED)
        }
        
        val auto = Button(this)
        fun label() {
            val on = settings.getBoolean("autoReturn", true)
            auto.text = if (on) "Auto \u2713" else "Auto \u2715"
            Ui.button(auto, false)
        }
        auto.setOnClickListener {
            settings.edit().putBoolean("autoReturn", !settings.getBoolean("autoReturn", true)).apply()
            label()
        }
        label()
        column.addView(top)

        chips = LinearLayout(this)
        top.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(auto, LinearLayout.LayoutParams(-2, -2))
        status?.gravity = Gravity.CENTER
        column.addView(status)

        orb = OrbView(this).apply {
            onPress = { listen() }
            onRelease = { release() }
        }
        column.addView(orb, LinearLayout.LayoutParams(-1, Ui.dp(this, 110)))

        val row = LinearLayout(this)
        column.addView(row, LinearLayout.LayoutParams(-1, -2))
        fun key(label: String, weight: Float, action: () -> Unit) {
            val button = Button(this).apply {
                text = label
                textSize = 18f
                setOnClickListener {
                    end()
                    action()
                }
            }
            row.addView(button, LinearLayout.LayoutParams(0, -2, weight))
            Ui.button(button, false)
        }
        key("\u2328", 1f) { back() }
        key("Space", 2f) { currentInputConnection?.commitText(" ", 1) }
        key("\u232B", 1f) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) }
        key("\u21B5", 1f) { sendKeyChar('\n') }
        refresh()
        return column
    }

    /** One chip for every downloaded language. */
    private fun refresh() {
        val row = chips ?: return
        row.removeAllViews()
        val list = Ui.downloaded(this)
        val saved = settings.getString("language", null) ?: java.util.Locale.getDefault().language
        fun chip(label: String, selected: Boolean, action: () -> Unit) {
            val button = Button(this).apply {
                text = label
                setOnClickListener { action() }
            }
            row.addView(button, LinearLayout.LayoutParams(-2, -2))
            Ui.button(button, selected)
        }
        for (language in list) {
            chip(language.name, language.code == saved) {
                end()
                settings.edit().putString("language", language.code).apply()
                refresh()
                Dictation.preload(this)
            }
        }
        chip(if (list.isEmpty()) "Download a language" else "+", false) { open(MainActivity::class.java) }
    }

    private fun open(screen: Class<*>) {
        startActivity(Intent(this, screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (restarting) return
        refresh()
        idle("Hold the mic and speak")
        Dictation.preload(this)
    }

    private fun listen() {
        end()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            status?.text = "Allow the microphone first"
            open(SetupActivity::class.java)
            return
        }
        val before = currentInputConnection?.getTextBeforeCursor(1, 0)
        prefix = if (before.isNullOrEmpty() || before.last().isWhitespace()) "" else " "
        status?.text = "Starting\u2026"
        session = Dictation(this, null, object : Dictation.Listener {
            override fun ready() {
                status?.text = "Listening, release to insert"
                orb?.state = OrbView.State.LISTENING
            }

            override fun level(value: Float) {
                orb?.level = value
            }

            override fun partial(text: String) {
                if (text.isNotEmpty()) currentInputConnection?.setComposingText(prefix + text, 1)
            }

            override fun done(text: String) {
                session = null
                if (text.isNotEmpty()) currentInputConnection?.commitText(prefix + text, 1)
                else currentInputConnection?.finishComposingText()
                idle(if (text.isEmpty()) "No words heard" else "Hold the mic and speak")
                if (text.isNotEmpty() && settings.getBoolean("autoReturn", true)) back()
            }

            override fun failed(message: String) {
                session = null
                currentInputConnection?.finishComposingText()
                idle(message)
            }
        }, hold = true).also { it.start() }
    }

    private fun release() {
        val current = session ?: return
        orb?.state = OrbView.State.WORKING
        status?.text = "Finishing\u2026"
        // A short tail, so the last syllable is not cut off.
        orb?.postDelayed({ current.stop() }, 250)
    }

    private fun idle(message: String) {
        status?.text = message
        orb?.level = 0f
        orb?.state = OrbView.State.IDLE
    }

    /** Ends a running dictation and keeps the text that is already there. */
    private fun end() {
        if (session == null) return
        session?.cancel()
        session = null
        currentInputConnection?.finishComposingText()
        idle("Hold the mic and speak")
    }

    /** Goes back to the keyboard that was in use before. */
    private fun back() {
        val switched = if (Build.VERSION.SDK_INT >= 28) {
            switchToPreviousInputMethod()
        } else {
            val manager = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            @Suppress("DEPRECATION")
            manager.switchToLastInputMethod(window?.window?.attributes?.token)
        }
        if (!switched) requestHideSelf(0)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        end()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        session?.cancel()
        Dictation.unload()
        super.onDestroy()
    }
}
