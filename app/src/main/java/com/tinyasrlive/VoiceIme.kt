package com.tinyasrlive

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** A voice-only input method with hold to talk. */
class VoiceIme : InputMethodService() {
    private var session: Dictation? = null
    private var status: TextView? = null
    private var orb: OrbView? = null
    private var picker: Button? = null
    private var list: LinearLayout? = null
    private var listScroll: ScrollView? = null
    private var delete: Button? = null
    private var prefix = ""
    private val settings by lazy { getSharedPreferences("settings", Context.MODE_PRIVATE) }

    private val repeat = object : Runnable {
        override fun run() {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            delete?.postDelayed(this, 50)
        }
    }

    override fun onEvaluateFullscreenMode() = false

    @SuppressLint("ClickableViewAccessibility")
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

        // Top row: language, status, auto-return.
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        column.addView(top)
        val language = Button(this).apply { setOnClickListener { showList(listScroll?.visibility != View.VISIBLE) } }
        picker = language
        top.addView(language, LinearLayout.LayoutParams(-2, -2))
        Ui.button(language, true)
        status = TextView(this).apply {
            textSize = 13f
            maxLines = 2
            gravity = Gravity.CENTER
            setTextColor(Ui.MUTED)
        }
        top.addView(status, LinearLayout.LayoutParams(0, -2, 1f))
        val auto = Button(this)
        fun label() {
            auto.text = if (settings.getBoolean("autoReturn", true)) "Auto \u2713" else "Auto \u2715"
        }
        auto.setOnClickListener {
            settings.edit().putBoolean("autoReturn", !settings.getBoolean("autoReturn", true)).apply()
            label()
        }
        label()
        top.addView(auto, LinearLayout.LayoutParams(-2, -2))
        Ui.button(auto, false)

        // The middle holds the mic, or the language list in its place.
        val middle = FrameLayout(this)
        column.addView(middle, LinearLayout.LayoutParams(-1, Ui.dp(this, 132)))
        orb = OrbView(this).apply {
            onPress = { listen() }
            onRelease = { release() }
        }
        middle.addView(orb, FrameLayout.LayoutParams(-1, -1))
        val items = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        list = items
        listScroll = ScrollView(this).apply {
            visibility = View.GONE
            addView(items)
        }
        middle.addView(listScroll, FrameLayout.LayoutParams(-1, -1))

        val row = LinearLayout(this)
        column.addView(row, LinearLayout.LayoutParams(-1, -2))
        fun key(label: String, weight: Float, action: () -> Unit): Button {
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
            return button
        }
        key("\u2328", 1f) { back() }
        key("Space", 2f) { currentInputConnection?.commitText(" ", 1) }
        val erase = key("\u232B", 1f) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) }
        delete = erase
        // One tap deletes one character; holding repeats.
        erase.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    end()
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                    v.postDelayed(repeat, 400)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    v.removeCallbacks(repeat)
                }
            }
            true
        }
        val enter = key("", 1f) { sendKeyChar('\n') }
        enter.contentDescription = "Enter"
        enter.foreground = getDrawable(R.drawable.ic_enter)
        enter.foregroundGravity = Gravity.CENTER
        refresh()
        return column
    }

    /** Fills the language button and the list behind it with the downloaded languages. */
    private fun refresh() {
        val items = list ?: return
        items.removeAllViews()
        val languages = Ui.downloaded(this)
        val saved = settings.getString("language", null) ?: java.util.Locale.getDefault().language
        picker?.text = (languages.firstOrNull { it.code == saved }?.name ?: "Language") + " \u25BE"
        fun item(label: String, selected: Boolean, action: () -> Unit) {
            val button = Button(this).apply {
                text = label
                setOnClickListener { action() }
            }
            items.addView(button, LinearLayout.LayoutParams(-1, -2))
            Ui.button(button, selected)
        }
        for (language in languages) {
            item(language.name, language.code == saved) {
                end()
                settings.edit().putString("language", language.code).apply()
                showList(false)
                refresh()
                Dictation.preload(this)
            }
        }
        item("Download more languages", false) { open(MainActivity::class.java) }
    }

    private fun showList(show: Boolean) {
        if (show) {
            end()
            refresh()
        }
        listScroll?.visibility = if (show) View.VISIBLE else View.GONE
        orb?.visibility = if (show) View.INVISIBLE else View.VISIBLE
    }

    private fun open(screen: Class<*>) {
        startActivity(Intent(this, screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (restarting) return
        showList(false)
        refresh()
        idle("Hold mic to speak")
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
                status?.text = "Release to insert"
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
                idle(if (text.isEmpty()) "No words heard" else "Hold mic to speak")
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
        idle("Hold mic to speak")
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
        delete?.removeCallbacks(repeat)
        end()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        delete?.removeCallbacks(repeat)
        session?.cancel()
        Dictation.unload()
        super.onDestroy()
    }
}
