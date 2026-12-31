package com.wristclaude.app

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.k2fsa.sherpa.onnx.*
import kotlin.math.max
import kotlin.math.sqrt

/**
 * The microphone. One thread either waits for "Hey Claude" (all on the watch, nothing is sent anywhere)
 * or records one question until the person stops talking.
 */
object Ear {
    const val RATE = 16000
    private const val STEP = 1600            // a tenth of a second
    private const val TAG = "WristEar"

    enum class Mode { OFF, WAKE, LISTEN }
    /** waitMs: how long to wait for the first word. keepTail: include what was said just before now. */
    private class Want(val mode: Mode, val waitMs: Int = 0, val keepTail: Boolean = false)

    interface Hears {
        fun called()
        /** null: nobody said anything. */
        fun heard(pcm: ShortArray?)
        fun broke(why: String)
    }

    @Volatile private var want = Want(Mode.OFF)
    @Volatile private var finishNow = false
    @Volatile var level = 0f
        private set
    @Volatile var running = false
        private set
    val mode get() = want.mode
    lateinit var hears: Hears

    private val lock = Any()
    private var spotter: KeywordSpotter? = null
    private var spotterSens = -1
    private var vad: Vad? = null

    fun off() { want = Want(Mode.OFF) }
    fun wake(c: Context) { if (want.mode != Mode.WAKE) go(c, Want(Mode.WAKE)) }
    fun listen(c: Context, waitMs: Int, keepTail: Boolean) { finishNow = false; go(c, Want(Mode.LISTEN, waitMs, keepTail)) }
    /** Take what was said so far instead of waiting for the pause. */
    fun finish() { finishNow = true }

    private fun go(c: Context, w: Want) = synchronized(lock) {
        want = w
        if (!running) {
            running = true
            val app = c.applicationContext
            Thread({ loop(app) }, "ear").start()
        }
    }

    @SuppressLint("MissingPermission")
    private fun open(): AudioRecord {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        // Room for four seconds, so nothing is lost while the detector loads.
        val r = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, max(min, RATE * 2 * 4))
        if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); throw IllegalStateException("busy") }
        r.startRecording()
        return r
    }

    private fun loop(c: Context) {
        var rec: AudioRecord? = null
        var stream: OnlineStream? = null
        try {
            rec = open()
            val buf = ShortArray(STEP)
            val tail = Tail(RATE * 3 / 2)
            val gate = Gate()
            var cur: Want? = null
            var take = Take(0)
            var bad = 0
            while (true) {
                val w = want
                if (w.mode == Mode.OFF) {
                    val done = synchronized(lock) { (want.mode == Mode.OFF).also { if (it) running = false } }
                    if (done) return
                    continue
                }
                if (w !== cur) {
                    cur = w
                    stream?.release(); stream = null
                    if (w.mode == Mode.WAKE) { loadSpotter(c); gate.shut() }
                    else {
                        loadVad(c)
                        take = Take(w.waitMs)
                        if (w.keepTail) take.before(tail.all())
                    }
                    Log.i(TAG, "now ${w.mode}")
                }
                val n = rec.read(buf, 0, STEP)
                if (n <= 0) { if (++bad > 20) throw IllegalStateException("read $n"); Thread.sleep(50); continue }
                bad = 0
                var sum = 0.0
                for (i in 0 until n) sum += buf[i].toDouble() * buf[i]
                val rms = (sqrt(sum / n) / 32768).toFloat()
                level = level * 0.4f + minOf(1f, rms * 9) * 0.6f

                if (w.mode == Mode.WAKE) {
                    // In a quiet room the detector sleeps, which is most of what saves battery.
                    val was = gate.open
                    val open = gate.hear(rms)
                    if (open) {
                        val s = spotter!!
                        if (!was || stream == null) {
                            stream?.release()
                            stream = s.createStream()
                            stream.acceptWaveform(floats(tail.last(RATE / 2)), RATE)
                        }
                        stream!!.acceptWaveform(floats(buf, n), RATE)
                        while (s.isReady(stream)) {
                            s.decode(stream)
                            if (s.getResult(stream).keyword.isNotEmpty()) {
                                Log.i(TAG, "called")
                                s.reset(stream)
                                tail.add(buf, n)
                                if (want === w) hears.called()
                                break
                            }
                        }
                    }
                    tail.add(buf, n)
                } else {
                    tail.add(buf, n)
                    take.add(buf, n)
                    val v = vad!!
                    take.windows { v.acceptWaveform(it) }
                    val talking = v.isSpeechDetected()
                    while (!v.empty()) v.pop()
                    val end = take.step(n * 1000 / RATE, talking)
                    if (end || finishNow) {
                        finishNow = false
                        // Quiet until the next order arrives, still recording into the tail.
                        val got = if (take.spoke) take.all() else null
                        tail.clear()
                        val idle = Want(Mode.WAKE)
                        val mine = synchronized(lock) { (want === w).also { if (it) want = if (Store.wake(c)) idle else Want(Mode.OFF) } }
                        if (mine) hears.heard(got)
                    }
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "mic", e)
            synchronized(lock) { running = false; want = Want(Mode.OFF) }
            hears.broke(if (e is IllegalStateException || e is SecurityException) "The watch wouldn't share its microphone. Try again." else "Listening stopped: ${e.javaClass.simpleName}")
        } finally {
            level = 0f
            try { stream?.release() } catch (e: Exception) { }
            try { rec?.stop() } catch (e: Exception) { }
            rec?.release()
        }
    }

    private fun loadVad(c: Context) {
        val v = vad
        if (v != null) { v.reset(); return }
        vad = Vad(c.assets, VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(model = "kws/silero_vad.onnx", threshold = 0.45f, minSilenceDuration = 0.25f,
                minSpeechDuration = 0.2f, windowSize = 512, maxSpeechDuration = 60f),
            sampleRate = RATE, numThreads = 1))
    }

    private fun loadSpotter(c: Context) {
        val sens = Store.int(c, "sens", 50)
        if (spotter != null && sens == spotterSens) return
        spotter?.release()
        spotterSens = sens
        spotter = KeywordSpotter(c.assets, KeywordSpotterConfig(
            featConfig = FeatureConfig(sampleRate = RATE, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(encoder = "kws/encoder.onnx", decoder = "kws/decoder.onnx", joiner = "kws/joiner.onnx"),
                tokens = "kws/tokens.txt", numThreads = 1),
            keywordsFile = "kws/keywords.txt", keywordsScore = Sense.score(sens), keywordsThreshold = Sense.threshold(sens), numTrailingBlanks = 1))
        Log.i(TAG, "detector ready")
    }

    private fun floats(a: ShortArray, n: Int = a.size) = FloatArray(n) { a[it] / 32768f }
}

/** Opens when something is louder than the room and stays open two seconds after. */
class Gate {
    var open = false
        private set
    private var floor = 0.01f
    private var left = 0

    fun hear(rms: Float): Boolean {
        floor = if (rms < floor) floor * 0.7f + rms * 0.3f else floor * 1.004f
        floor = floor.coerceIn(0.0006f, 0.05f)
        if (rms > floor * 1.7f) left = 20 else if (left > 0) left--
        open = left > 0
        return open
    }

    fun shut() { left = 0; open = false }
}

/** The last moments of sound, always kept so the first words aren't cut off. */
class Tail(private val size: Int) {
    private val a = ShortArray(size)
    private var at = 0
    private var have = 0

    fun add(b: ShortArray, n: Int) {
        for (i in 0 until n) { a[at] = b[i]; at = (at + 1) % size }
        have = minOf(size, have + n)
    }

    fun last(n: Int): ShortArray { val m = minOf(n, have); return ShortArray(m) { a[((at - m + it) % size + size) % size] } }
    fun all() = last(have)
    fun clear() { have = 0 }
}

/** One question being recorded, and the decision that it has ended. */
class Take(private val waitMs: Int) {
    private var a = ShortArray(Ear.RATE * 8)
    private var n = 0
    private var fed = 0
    private var ms = 0
    private var quiet = 0
    var spoke = false
        private set

    /** Sound from before now is kept in the recording but doesn't count as having started to speak. */
    fun before(b: ShortArray) { add(b); fed = n }

    fun add(b: ShortArray, len: Int = b.size) {
        if (n + len > a.size) a = a.copyOf(maxOf(a.size * 2, n + len))
        b.copyInto(a, n, 0, len)
        n += len
    }

    fun windows(f: (FloatArray) -> Unit) {
        while (n - fed >= 512) { val s = fed; f(FloatArray(512) { a[s + it] / 32768f }); fed += 512 }
    }

    /** True when the question is over, or nobody spoke in time. */
    fun step(took: Int, talking: Boolean): Boolean {
        ms += took
        if (talking) { spoke = true; quiet = 0 } else quiet += took
        return if (spoke) quiet >= 1000 || ms > 45000 else ms >= waitMs
    }

    fun all() = a.copyOf(n)
}

/** The sensitivity slider, 0 to 100, as the detector's own numbers. */
object Sense {
    fun score(s: Int) = 1.5f + s / 100f
    fun threshold(s: Int) = 0.25f - 0.2f * s / 100f
}
