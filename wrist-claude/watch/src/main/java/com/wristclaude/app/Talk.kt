package com.wristclaude.app

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** The conversation: listening, thinking, speaking, then listening again for a follow-up. Main thread only. */
object Talk : Ear.Hears {
    enum class State { IDLE, LISTENING, THINKING, SPEAKING }

    private const val FORGET_MS = 15 * 60_000L
    private const val KEEP = 12
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var app: Context
    private var set = false

    var state = State.IDLE; private set
    var question = ""; private set
    var answer = ""; private set
    /** What to show under the picture when it isn't obvious. */
    var note = ""; private set
    val screens = LinkedHashSet<() -> Unit>()

    private val turns = ArrayList<Brain.Turn>()
    private var last = 0L
    /** Goes up whenever something new starts, so late replies from the old one are dropped. */
    @Volatile private var round = 0
    private var retried = false
    /** Woken by voice and not yet confirmed by the words that were heard. */
    private var doubt = false
    private var system: SpeechRecognizer? = null

    fun setUp(c: Context) {
        if (set) return
        set = true
        app = c.applicationContext
        Ear.hears = this
    }

    fun mayHear(c: Context) = c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    // ---- starting and stopping

    /** From a button press or after "Hey Claude" (then what was said right after it is kept). */
    fun start(woken: Boolean = false) {
        if (Store.str(app, "claude_key").isBlank()) { fail("Open Wrist Claude on your phone and add your Claude key there."); return }
        if (!mayHear(app)) { fail("Tap to allow the microphone."); return }
        quiet()
        if (System.currentTimeMillis() - last > FORGET_MS) turns.clear()
        retried = false
        doubt = woken
        question = ""; answer = ""
        buzz(if (woken) 2 else 1)
        listen(7000, woken)
    }

    private fun listen(wait: Int, tail: Boolean) {
        val r = ++round
        note = ""
        to(State.LISTENING)
        Voice.warm(app)
        if (Store.str(app, "groq_key").isNotBlank()) Ear.listen(app, wait, tail)
        else { Ear.off(); ui.post(object : Runnable {
            override fun run() { if (r == round) if (Ear.running) ui.postDelayed(this, 40) else systemListen(r) }
        }) }
    }

    /** A tap: begin, send now, or be quiet, whichever fits. */
    fun tap() {
        when (state) {
            State.IDLE -> start()
            State.LISTENING -> if (system != null) system?.stopListening() else Ear.finish()
            else -> stop()
        }
    }

    fun stop() {
        quiet()
        note = ""
        to(State.IDLE)
    }

    fun fresh() { turns.clear(); question = ""; answer = ""; stop() }

    private fun quiet() {
        round++
        Voice.hush()
        system?.let { try { it.cancel(); it.destroy() } catch (e: Exception) { } }
        system = null
    }

    private fun fail(why: String) {
        quiet()
        note = why
        to(State.IDLE)
        Store.set(app, "problem", why)
        Link.report(app)
        // Hands are busy, so say it too.
        if (Store.flag(app, "speak", true)) { Voice.begin(app) { }; Voice.say(app, why); Voice.close() }
    }

    private fun to(s: State) {
        state = s
        EarService.sync(app)
        show()
    }

    private fun show() = screens.toList().forEach { it() }

    // ---- from the microphone (on its own thread)

    override fun called() {
        ui.post {
            // Both copies of the detector can report the same call.
            if (!Store.wake(app) || state == State.LISTENING) return@post
            Log.i("WristTalk", "called")
            EarService.lightUp(app)
            start(woken = true)
        }
    }

    override fun heard(pcm: ShortArray?) {
        val r = round
        if (pcm == null) { ui.post { if (r == round && state == State.LISTENING) { note = if (answer.isEmpty()) "I didn't hear anything." else ""; quiet(); to(State.IDLE) } }; return }
        ui.post { if (r == round) to(State.THINKING) }
        Thread {
            try {
                val (audio, name) = Pack.pack(app, pcm)
                val s = twice { Groq.transcribe(audio, name, Store.str(app, "groq_key"), Store.str(app, "words")) }
                ui.post { if (r == round) said(s) }
            } catch (e: Exception) {
                ui.post { if (r == round) fail(told(e)) }
            }
        }.start()
    }

    override fun maybe(pcm: ShortArray) {
        val r = round
        Thread {
            try {
                val (audio, name) = Pack.pack(app, pcm)
                val s = Groq.transcribe(audio, name, Store.str(app, "groq_key"), Store.str(app, "words"))
                ui.post {
                    if (r != round || state != State.LISTENING || Ear.speaking) return@post
                    // A quick question was already over, or it was never a call. Only the name: keep listening.
                    if (!Words.wasCalled(s) || Words.withoutCall(s).split(" ").size > 1) said(s)
                }
            } catch (e: Exception) { }
        }.start()
    }

    override fun broke(why: String) { ui.post { if (state == State.LISTENING) fail(why) else { Store.set(app, "problem", why); Link.report(app); EarService.sync(app) } } }

    /** Without a Groq key the watch's own speech recognition does it. */
    private fun systemListen(r: Int) {
        if (!SpeechRecognizer.isRecognitionAvailable(app)) { fail("This watch has no speech recognition of its own. Add a free Groq key in the phone app."); return }
        val other = PassSpeech.other(app)
        val s = if (other != null) SpeechRecognizer.createSpeechRecognizer(app, other) else SpeechRecognizer.createSpeechRecognizer(app)
        system = s
        s.setRecognitionListener(object : RecognitionListener {
            override fun onResults(b: Bundle) {
                if (r != round) return
                val t = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                s.destroy(); system = null
                to(State.THINKING)
                said(t)
            }
            override fun onError(e: Int) {
                if (r != round) return
                if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) { quiet(); note = if (answer.isEmpty()) "I didn't hear anything." else ""; to(State.IDLE) }
                else fail("The watch's speech recognition had a problem ($e). A free Groq key in the phone app works better.")
            }
            override fun onReadyForSpeech(b: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(b: Bundle?) {}
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        s.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app.packageName))
    }

    // ---- the question and the answer

    private fun said(raw: String) {
        if (doubt && !Words.wasCalled(raw)) { Log.i("WristTalk", "not meant for Claude"); stop(); return }
        doubt = false
        val s = Words.withoutCall(raw)
        if (s.isEmpty() || s.none { it.isLetterOrDigit() }) {
            // Only "Hey Claude" so far: the question is still coming.
            if (!retried) { retried = true; listen(6000, false) } else stop()
            return
        }
        if (Words.isStop(s)) { stop(); return }
        if (Words.isFresh(s)) { fresh(); note = "New conversation"; show(); return }
        ask(s)
    }

    private fun ask(q: String) {
        val r = ++round
        question = q; answer = ""; note = ""
        turns.add(Brain.Turn("user", q))
        while (turns.size > KEEP || turns.first().who != "user") turns.removeAt(0)
        to(State.THINKING)
        val aloud = Store.flag(app, "speak", true)
        if (aloud) Voice.begin(app) { if (r == round) spoken() }
        val now = SimpleDateFormat("EEEE, MMMM d, yyyy, h:mm a", Locale.US).format(Date()) + ", " + TimeZone.getDefault().id
        val body = Brain.body(Store.str(app, "model", Brain.HAIKU), Store.str(app, "about"), now, Store.flag(app, "search", true), turns)
        val key = Store.str(app, "claude_key").trim()
        val all = StringBuilder()
        var sent = 0
        Thread {
            var wrong: String? = null
            try {
                twice { Brain.ask(key, body, { r == round },
                    onSearch = { ui.post { if (r == round && state == State.THINKING) { note = "Looking it up…"; show() } } },
                    onText = { t -> ui.post {
                        if (r != round) return@post
                        all.append(t)
                        answer = Words.speakable(all.toString())
                        note = ""
                        if (aloud) {
                            var n = Words.ready(all.substring(sent))
                            while (n > 0) { Voice.say(app, all.substring(sent, sent + n)); sent += n; n = Words.ready(all.substring(sent)) }
                        }
                        if (aloud && sent > 0 && state != State.SPEAKING) to(State.SPEAKING) else show()
                    } }) }
            } catch (e: Exception) { wrong = told(e) }
            ui.post {
                if (r != round) return@post
                val w = wrong
                if (all.isBlank()) { turns.removeLastOrNull(); fail(w ?: "Claude had no answer to that one. Try asking another way."); return@post }
                turns.add(Brain.Turn("assistant", all.toString().trim()))
                last = System.currentTimeMillis()
                Store.set(app, "last_q", q); Store.set(app, "last_a", answer); Store.set(app, "last_at", last)
                Store.set(app, "problem", w ?: "")
                Link.report(app)
                if (aloud) {
                    if (sent < all.length) Voice.say(app, all.substring(sent))
                    if (state != State.SPEAKING) to(State.SPEAKING)
                    Voice.close()
                } else { buzz(1); stop() }
                if (w != null) { note = w; show() }
            }
        }.start()
    }

    private fun spoken() {
        val s = Store.int(app, "follow", 6)
        if (s <= 0) { stop(); return }
        retried = true
        buzz(0)
        listen(s * 1000, false)
    }

    private fun told(e: Exception): String {
        Log.w("WristTalk", "went wrong: ${e.javaClass.simpleName} ${e.message}")
        return if (e is Told) e.message!! else "No internet on the watch right now. Try again."
    }

    private fun buzz(kind: Int) {
        val p = Store.int(app, "fx_buzz", 60)
        if (p <= 0) return
        val a = (p * 2.55f).toInt().coerceIn(1, 255)
        val v = app.getSystemService(Vibrator::class.java) ?: return
        v.vibrate(when (kind) {
            0 -> VibrationEffect.createOneShot(18, a)
            1 -> VibrationEffect.createOneShot(40, a)
            else -> VibrationEffect.createWaveform(longArrayOf(0, 35, 70, 45), intArrayOf(0, a, 0, a), -1)
        })
    }
}
