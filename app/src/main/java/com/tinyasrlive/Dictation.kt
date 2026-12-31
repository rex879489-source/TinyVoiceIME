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
import kotlin.math.sqrt

/** One dictation from the microphone. With [hold] it runs until [stop]; without, a pause ends it. */
internal class Dictation(
    context: Context,
    private val wanted: String?,
    private val listener: Listener,
    private val hold: Boolean = false
) {
    interface Listener {
        fun ready() {}
        fun level(value: Float) {}
        fun partial(text: String) {}
        fun done(text: String) {}
        fun failed(message: String) {}
    }

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val blocks = LinkedBlockingQueue<FloatArray>()
    private var reader: Thread? = null
    @Volatile private var stopped = false
    @Volatile private var cancelled = false

    fun stop() {
        stopped = true
    }

    fun cancel() {
        cancelled = true
        stopped = true
    }

    fun start() {
        active?.cancel()
        active = this
        timer.removeCallbacks(idle)
        // The microphone opens at once, on this thread, even while the model is still loading.
        try {
            record()
        } catch (e: Throwable) {
            report { listener.failed("Could not go on: ${e.message}") }
            return
        }
        report { listener.ready() }
        worker.execute {
            try {
                if (!cancelled) listen()
            } catch (e: Throwable) {
                report { listener.failed("Could not go on: ${e.message}") }
            } finally {
                stopped = true
                unload()
            }
        }
    }

    private fun report(action: () -> Unit) {
        main.post { if (!cancelled) action() }
    }

    @SuppressLint("MissingPermission")
    private fun record() {
        val mono = AudioFormat.CHANNEL_IN_MONO
        val pcm = AudioFormat.ENCODING_PCM_16BIT
        val room = maxOf(2 * Mel.RATE, AudioRecord.getMinBufferSize(Mel.RATE, mono, pcm))
        val record = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, Mel.RATE, mono, pcm, room)
        try {
            check(record.state == AudioRecord.STATE_INITIALIZED) { "the microphone is busy." }
            record.startRecording()
        } catch (e: Throwable) {
            record.release()
            throw e
        }
        reader = thread(name = "Dictation") {
            try {
                val block = ShortArray(Mel.RATE / 25)
                while (!stopped) {
                    val n = record.read(block, 0, block.size)
                    if (n <= 0) break
                    val samples = FloatArray(n) { block[it] / 32768f }
                    blocks.add(samples)
                    var sum = 0f
                    for (s in samples) sum += s * s
                    val level = sqrt(sum / n)
                    report { listener.level(level) }
                }
            } finally {
                record.release()
            }
        }
    }

    private fun language(): Language {
        val all = Models.languages(app)
        val settings = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val saved = settings.getString("language", null) ?: java.util.Locale.getDefault().language
        val asked = wanted?.substringBefore('-')
        val gpu = settings.getBoolean("gpu", true)
        return all.firstOrNull { it.code == asked && Models.ready(Models.root(app), it.pack, gpu) }
            ?: all.firstOrNull { it.code == saved }
            ?: all.first { it.code == "en" }
    }

    private fun model(language: Language): TinyAsr? {
        val pack = language.pack
        if (loaded == pack.name) return asr
        val settings = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
        var gpu = settings.getBoolean("gpu", true)
        val root = Models.root(app)
        if (!Models.ready(root, pack, gpu)) return null
        release()
        val dir = root.resolve(pack.name)
        if (gpu) {
            try {
                // Kept in files, not in the cache folder, so Android does not clear the compiled programs.
                asr = TinyAsr(dir, true, app.filesDir.resolve("gpu"))
            } catch (e: Throwable) {
                gpu = false
                settings.edit().putBoolean("gpu", false).apply()
                if (!Models.ready(root, pack, false)) return null
            }
        }
        if (asr == null) asr = TinyAsr(dir, false)
        loaded = pack.name
        // One second of silence, so the first real words are not slower than the next ones.
        runCatching { asr?.recognize(FloatArray(Mel.RATE), language.index) }
        return asr
    }

    private fun listen() {
        val language = language()
        val model = model(language)
        if (model == null) {
            report { listener.failed("Download ${language.name} in TinyVoiceIME first.") }
            return
        }
        val live = Live(model, language.index)
        var new = 0
        var last = ""
        var changed = System.nanoTime()
        while (!cancelled && (reader?.isAlive == true || blocks.isNotEmpty())) {
            var block: FloatArray? = blocks.poll(50, TimeUnit.MILLISECONDS)
            while (block != null) {
                live.add(block)
                new += block.size
                // Sound that waited for the model goes in step by step, as if it were live.
                block = if (new < Live.STEP) blocks.poll() else null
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
            val quiet = (System.nanoTime() - changed) / 1e9
            if (!hold && quiet > if (last.isEmpty()) 8.0 else 3.0) stopped = true
        }
        if (cancelled) return
        live.finish()
        val text = (live.done + live.draft).trim()
        report { listener.done(text) }
    }

    companion object {
        private const val KEEP = 5 * 60 * 1000L
        private var active: Dictation? = null
        private var asr: TinyAsr? = null // the worker thread owns it
        private var loaded: String? = null
        private val timer = Handler(Looper.getMainLooper())
        private val idle = Runnable { worker.execute { release() } }

        private fun release() {
            asr?.close()
            asr = null
            loaded = null
        }

        /** Loads the chosen model ahead of the first words. */
        fun preload(context: Context) {
            val quiet = Dictation(context, null, object : Listener {})
            worker.execute { runCatching { quiet.model(quiet.language()) } }
            unload()
        }

        /** Frees the model after some idle minutes, so switching back to voice input is instant. */
        fun unload() {
            timer.removeCallbacks(idle)
            timer.postDelayed(idle, KEEP)
        }
    }
}
