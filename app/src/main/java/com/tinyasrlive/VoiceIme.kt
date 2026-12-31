package com.tinyasrlive

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** A voice-only input method. Other keyboards switch to it from their microphone key. */
class VoiceIme : InputMethodService() {
    private var session: Dictation? = null
    private var status: TextView? = null
    private var mic: Button? = null
    private var prefix = ""

    override fun onEvaluateFullscreenMode() = false

    override fun onCreateInputView(): View {
        val pad = (12 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(pad, pad, pad, pad)
            setOnApplyWindowInsetsListener { v, w ->
                @Suppress("DEPRECATION")
                v.setPadding(pad, pad, pad, pad + w.systemWindowInsetBottom)
                w
            }
        }
        status = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.rgb(20, 24, 32))
            gravity = android.view.Gravity.CENTER
        }
        column.addView(status, LinearLayout.LayoutParams(-1, -2))
        mic = Button(this).apply {
            isAllCaps = false
            textSize = 22f
            setOnClickListener { if (session != null) session?.stop() else listen() }
        }
        column.addView(mic, LinearLayout.LayoutParams(-1, 5 * pad + pad))
        val row = LinearLayout(this)
        column.addView(row, LinearLayout.LayoutParams(-1, -2))
        fun key(label: String, action: () -> Unit) {
            row.addView(Button(this).apply {
                text = label
                isAllCaps = false
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        key("Keyboard") {
            end()
            back()
        }
        key("Space") {
            end()
            currentInputConnection?.commitText(" ", 1)
        }
        key("Delete") {
            end()
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
        key("Enter") {
            end()
            sendKeyChar('\n')
        }
        return column
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (!restarting) listen()
    }

    private fun listen() {
        end()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            status?.text = "Allow the microphone in TinyVoiceIME first."
            mic?.text = "Open setup"
            mic?.setOnClickListener {
                startActivity(Intent(this, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return
        }
        mic?.setOnClickListener { if (session != null) session?.stop() else listen() }
        val before = currentInputConnection?.getTextBeforeCursor(1, 0)
        prefix = if (before.isNullOrEmpty() || before.last().isWhitespace()) "" else " "
        status?.text = "Preparing…"
        mic?.text = "Stop"
        session = Dictation(this, null, object : Dictation.Listener {
            override fun ready() {
                status?.text = "Listening"
            }

            override fun partial(text: String) {
                if (text.isNotEmpty()) currentInputConnection?.setComposingText(prefix + text, 1)
            }

            override fun done(text: String) {
                session = null
                if (text.isNotEmpty()) currentInputConnection?.commitText(prefix + text, 1)
                idle("Tap to speak")
                if (text.isNotEmpty()) back()
            }

            override fun failed(message: String) {
                session = null
                currentInputConnection?.finishComposingText()
                idle(message)
            }
        }).also { it.start() }
    }

    private fun idle(message: String) {
        status?.text = message
        mic?.text = "Speak"
    }

    /** Ends a running dictation and keeps the text that is already there. */
    private fun end() {
        if (session == null) return
        session?.cancel()
        session = null
        currentInputConnection?.finishComposingText()
        idle("Tap to speak")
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
