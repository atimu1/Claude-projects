package com.wristclaude.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Reads the answer out loud, sentence by sentence as it arrives. Main thread only. */
object Voice {
    private val ui = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var broken = false
    private val waiting = ArrayList<String>()
    private var left = 0
    private var n = 0
    private var round = 0
    private var closing = false
    private var done: (() -> Unit)? = null
    private var focus: AudioFocusRequest? = null

    private val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

    fun warm(c: Context) {
        if (tts != null && !broken) return
        broken = false; ready = false
        var made: TextToSpeech? = null
        made = TextToSpeech(c.applicationContext) { st ->
            ui.post {
                if (st != TextToSpeech.SUCCESS) {
                    broken = true; waiting.clear()
                    Store.set(c, "problem", "This watch has no voice to read answers with. Install Speech Services by Google from its Play Store.")
                    Link.report(c.applicationContext)
                    finishIfDone(); return@post
                }
                val t = made ?: return@post
                t.setAudioAttributes(sound)
                if (t.setLanguage(Locale.getDefault()) < 0) t.setLanguage(Locale.US)
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String) {}
                    override fun onDone(id: String) = ended(id)
                    @Deprecated("old") override fun onError(id: String) = ended(id)
                    override fun onError(id: String, code: Int) = ended(id)
                    override fun onStop(id: String, interrupted: Boolean) = ended(id)
                })
                ready = true
                val w = ArrayList(waiting); waiting.clear()
                w.forEach { speak(c, it) }
                finishIfDone()
            }
        }
        tts = made
    }

    fun begin(c: Context, whenDone: () -> Unit) {
        hush()
        warm(c)
        done = whenDone
        closing = false
        val am = c.getSystemService(AudioManager::class.java)
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(sound).build().also { am.requestAudioFocus(it) }
        app = c.applicationContext
    }

    private var app: Context? = null

    fun say(c: Context, s: String) {
        val t = Words.speakable(s)
        if (t.none { it.isLetterOrDigit() } || broken) return
        if (ready) speak(c, t) else waiting.add(t)
    }

    private fun speak(c: Context, s: String) {
        val t = tts ?: return
        t.setSpeechRate(0.6f + Store.int(c, "rate", 45) / 100f)
        if (t.speak(s, TextToSpeech.QUEUE_ADD, null, "$round:${n++}") == TextToSpeech.SUCCESS) left++ else broken = true
    }

    /** No more text is coming; whenDone runs after the last word. */
    fun close() { closing = true; finishIfDone() }

    private fun ended(id: String) { ui.post { if (id.startsWith("$round:")) { left--; finishIfDone() } } }

    private fun finishIfDone() {
        if (!closing || left > 0 || waiting.isNotEmpty()) return
        val d = done ?: return
        done = null
        release()
        d()
    }

    fun hush() {
        round++
        done = null; left = 0; waiting.clear(); closing = false
        try { tts?.stop() } catch (e: Exception) { }
        release()
    }

    private fun release() {
        focus?.let { app?.getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(it) }
        focus = null
    }
}
