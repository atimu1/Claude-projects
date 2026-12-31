package com.wristclaude.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/** Android keeps this running while the app is the watch's assistant, so "Hey Claude" comes back after a restart. */
class AssistService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        if (Store.wake(this)) EarService.sync(this)
    }
}

class AssistSessions : VoiceInteractionSessionService() {
    override fun onNewSession(b: Bundle?) = object : VoiceInteractionSession(this) {
        override fun onShow(args: Bundle?, flags: Int) {
            super.onShow(args, flags)
            context.startActivity(Intent(context, AskActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            hide()
        }
    }
}

/** Android insists an assistant names a speech recognizer. This one hands every request to the watch's real one. */
class PassSpeech : RecognitionService() {
    companion object {
        fun other(c: Context): ComponentName? = c.packageManager
            .queryIntentServices(Intent("android.speech.RecognitionService"), 0)
            .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
            .filter { it.packageName != c.packageName }
            .sortedByDescending { it.packageName.contains("google") }.firstOrNull()
    }

    private var real: SpeechRecognizer? = null

    override fun onStartListening(i: Intent, cb: Callback) {
        val o = other(this)
        if (o == null) { try { cb.error(SpeechRecognizer.ERROR_CLIENT) } catch (e: Exception) { }; return }
        real?.destroy()
        real = SpeechRecognizer.createSpeechRecognizer(this, o).also {
            it.setRecognitionListener(object : RecognitionListener {
                private fun pass(f: () -> Unit) { try { f() } catch (e: Exception) { } }
                override fun onReadyForSpeech(b: Bundle?) = pass { cb.readyForSpeech(b ?: Bundle()) }
                override fun onBeginningOfSpeech() = pass { cb.beginningOfSpeech() }
                override fun onRmsChanged(v: Float) = pass { cb.rmsChanged(v) }
                override fun onBufferReceived(b: ByteArray?) = pass { cb.bufferReceived(b ?: ByteArray(0)) }
                override fun onEndOfSpeech() = pass { cb.endOfSpeech() }
                override fun onError(e: Int) = pass { cb.error(e) }
                override fun onResults(b: Bundle?) = pass { cb.results(b ?: Bundle()) }
                override fun onPartialResults(b: Bundle?) = pass { cb.partialResults(b ?: Bundle()) }
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            it.startListening(i)
        }
    }

    override fun onStopListening(cb: Callback) { real?.stopListening() }
    override fun onCancel(cb: Callback) { real?.cancel() }
    override fun onDestroy() { real?.destroy(); super.onDestroy() }
}
