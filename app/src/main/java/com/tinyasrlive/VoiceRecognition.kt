package com.tinyasrlive

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** The system speech service, for apps and keyboards that use SpeechRecognizer. */
class VoiceRecognition : RecognitionService() {
    private var session: Dictation? = null

    override fun onStartListening(intent: Intent, callback: Callback) {
        fun tell(action: () -> Unit) {
            runCatching(action)
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            tell { callback.error(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) }
            return
        }
        fun results(text: String) = Bundle().apply {
            putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
        }
        var began = false
        val language = intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)
        val wantsPartial = intent.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        session = Dictation(this, language, object : Dictation.Listener {
            override fun ready() = tell { callback.readyForSpeech(Bundle()) }

            override fun partial(text: String) = tell {
                if (!began) callback.beginningOfSpeech()
                began = true
                if (wantsPartial) callback.partialResults(results(text))
            }

            override fun done(text: String) = tell {
                callback.endOfSpeech()
                if (text.isEmpty()) callback.error(SpeechRecognizer.ERROR_NO_MATCH)
                else callback.results(results(text))
            }

            override fun failed(message: String) = tell { callback.error(SpeechRecognizer.ERROR_CLIENT) }
        }).also { it.start() }
    }

    override fun onStopListening(callback: Callback) {
        session?.stop()
    }

    override fun onCancel(callback: Callback) {
        session?.cancel()
        session = null
    }

    override fun onDestroy() {
        session?.cancel()
        Dictation.unload()
        super.onDestroy()
    }
}
