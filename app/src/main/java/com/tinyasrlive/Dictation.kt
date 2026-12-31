package com.tinyasrlive

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** One dictation from the microphone. The voice input and the speech service both use it. */
internal class Dictation(
    context: Context,
    private val wanted: String?,
    private val listener: Listener
) {
    interface Listener {
        fun ready()
        fun partial(text: String)
        fun done(text: String)
        fun failed(message: String)
    }

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var stopped = false
    @Volatile private var cancelled = false

    /** Ends the recording; the last text still arrives. */
    fun stop() {
        stopped = true
    }

    /** Ends the recording; nothing more is reported. */
    fun cancel() {
        cancelled = true
        stopped = true
    }

    fun start() {
        active?.cancel()
        active = this
        worker.execute {
            try {
                if (!cancelled) listen()
            } catch (e: Throwable) {
                report { listener.failed("Could not go on: ${e.message}") }
            }
        }
    }

    private fun report(action: () -> Unit) {
        main.post { if (!cancelled) action() }
    }

    private fun language(): Language {
        val all = Models.languages(app)
        val saved = app.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("language", null)
            ?: java.util.Locale.getDefault().language
        val asked = wanted?.substringBefore('-')
        val gpu = app.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("gpu", true)
        return all.firstOrNull { it.code == asked && Models.ready(Models.root(app), it.pack, gpu) }
            ?: all.firstOrNull { it.code == saved }
            ?: all.first { it.code == "en" }
    }

    private fun model(pack: Pack): TinyAsr? {
        if (loaded == pack.name) return asr
        release()
        val settings = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
        var gpu = settings.getBoolean("gpu", true)
        val root = Models.root(app)
        if (!Models.ready(root, pack, gpu)) return null
        val dir = root.resolve(pack.name)
        if (gpu) {
            try {
                asr = TinyAsr(dir, true, app.cacheDir.resolve("gpu"))
            } catch (e: Throwable) {
                gpu = false
                settings.edit().putBoolean("gpu", false).apply()
                if (!Models.ready(root, pack, false)) return null
            }
        }
        if (asr == null) asr = TinyAsr(dir, false)
        loaded = pack.name
        return asr
    }

    @SuppressLint("MissingPermission")
    private fun listen() {
        val language = language()
        val model = model(language.pack)
        if (model == null) {
            report { listener.failed("Open TinyVoiceIME and download ${language.name}.") }
            return
        }
        val live = Live(model, language.index)
        val mono = AudioFormat.CHANNEL_IN_MONO
        val pcm = AudioFormat.ENCODING_PCM_16BIT
        val room = maxOf(2 * Mel.RATE, AudioRecord.getMinBufferSize(Mel.RATE, mono, pcm))
        val record = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, Mel.RATE, mono, pcm, room)
        val blocks = LinkedBlockingQueue<FloatArray>()
        var reader: Thread? = null
        try {
            check(record.state == AudioRecord.STATE_INITIALIZED) { "the microphone is busy." }
            record.startRecording()
            reader = thread(name = "Dictation") {
                val block = ShortArray(Mel.RATE / 25)
                while (!stopped) {
                    val n = record.read(block, 0, block.size)
                    if (n <= 0) break
                    blocks.add(FloatArray(n) { block[it] / 32768f })
                }
            }
            report { listener.ready() }
            var new = 0
            var last = ""
            var changed = System.nanoTime()
            while (!cancelled && (reader.isAlive || blocks.isNotEmpty())) {
                var block: FloatArray? = blocks.poll(50, TimeUnit.MILLISECONDS)
                while (block != null) {
                    live.add(block)
                    new += block.size
                    block = blocks.poll()
                }
                if (new < Live.STEP) continue
                new = 0
                live.hear()
                val text = (live.done + live.draft).trim()
                if (text != last) {
                    last = text
                    changed = System.nanoTime()
                    report { listener.partial(text) }
                }
                // Stop by itself after a pause.
                val quiet = (System.nanoTime() - changed) / 1e9
                if (quiet > if (last.isEmpty()) 8.0 else 3.0) stopped = true
            }
            if (cancelled) return
            live.finish()
            val text = (live.done + live.draft).trim()
            report { listener.done(text) }
        } finally {
            stopped = true
            reader?.join(500)
            record.release()
        }
    }

    companion object {
        private var active: Dictation? = null
        private var asr: TinyAsr? = null // the worker thread owns it
        private var loaded: String? = null

        private fun release() {
            asr?.close()
            asr = null
            loaded = null
        }

        fun unload() {
            worker.execute { release() }
        }
    }
}
