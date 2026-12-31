package com.wristclaude.app

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.*
import kotlin.math.pow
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
        /** After a call, when nothing more was said for a moment: the question may already be in here. */
        fun maybe(pcm: ShortArray)
        fun broke(why: String)
    }

    @Volatile private var want = Want(Mode.OFF)
    @Volatile private var finishNow = false
    @Volatile var level = 0f
        private set
    @Volatile var running = false
        private set
    /** Somebody has started on the question being recorded now. */
    @Volatile var speaking = false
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

    private fun loop(c: Context) {
        var rec: Mic? = null
        var ears: Listener? = null
        try {
            rec = Mic(c)
            val buf = ShortArray(STEP)
            val tail = Tail(RATE * 2)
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
                    ears?.close()
                    if (w.mode == Mode.WAKE) { val old = spotter; val s = loadSpotter(c); if (ears == null || s !== old) ears = Listener(s); gate.shut() }
                    else {
                        loadVad(c)
                        take = Take(w.waitMs)
                        speaking = false
                        if (w.keepTail) take.before(tail.all())
                    }
                    Log.i(TAG, "now ${w.mode}")
                }
                val n = rec.read(buf, STEP)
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
                        val l = ears!!
                        if (!was || !l.isOpen) l.open(floats(tail.last(RATE / 2)))
                        if (l.hear(floats(buf, n))) {
                            Log.i(TAG, "called")
                            tail.add(buf, n)
                            if (want === w) hears.called()
                            continue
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
                    speaking = take.spoke
                    if (w.keepTail && take.lull()) hears.maybe(take.all())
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
            try { ears?.close() } catch (e: Exception) { }
            rec?.close()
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

    private fun loadSpotter(c: Context): KeywordSpotter {
        val sens = Store.int(c, "sens", 50)
        spotter?.let { if (sens == spotterSens) return it }
        spotter?.release()
        spotterSens = sens
        spotter = KeywordSpotter(c.assets, KeywordSpotterConfig(
            featConfig = FeatureConfig(sampleRate = RATE, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(encoder = "kws/encoder.onnx", decoder = "kws/decoder.onnx", joiner = "kws/joiner.onnx"),
                tokens = "kws/tokens.txt", numThreads = 1),
            keywordsFile = "kws/keywords.txt", keywordsScore = Sense.score(sens), keywordsThreshold = Sense.threshold(sens), numTrailingBlanks = 1))
        Log.i(TAG, "detector ready")
        return spotter!!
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

    /** True once, when nobody has said anything for the first 1.2 seconds. */
    fun lull(): Boolean = (!spoke && !lulled && ms >= 1200).also { if (it) lulled = true }
    private var lulled = false

    fun all() = a.copyOf(n)
}

/** The sensitivity slider, 0 to 100, as the detector's own numbers. The range comes from test/wake.py. */
object Sense {
    fun score(s: Int) = if (s <= 50) 2f + s / 25f else 4f + (s - 50) * 0.08f
    fun threshold(s: Int): Float = if (s <= 50) (0.12 * (0.03 / 0.12).pow(s / 50.0)).toFloat() else (0.03 * (0.005 / 0.03).pow((s - 50) / 50.0)).toFloat()
}

/**
 * Two copies of the detector, the second a moment behind: it judges sound in fixed blocks, and a call that
 * falls badly in one copy's blocks falls well in the other's. A watch too slow for both keeps one.
 */
class Listener(private val s: KeywordSpotter) {
    private var both = true
    private var streams = emptyList<OnlineStream>()
    private var heardMs = 0L
    private var workedMs = 0L

    fun open(before: FloatArray) {
        close()
        streams = List(if (both) 2 else 1) { j -> s.createStream().also { it.acceptWaveform(FloatArray(1 + j * 2560), Ear.RATE); it.acceptWaveform(before, Ear.RATE) } }
    }

    val isOpen get() = streams.isNotEmpty()

    fun hear(x: FloatArray): Boolean {
        val t = SystemClock.elapsedRealtime()
        var called = false
        for (st in streams) {
            st.acceptWaveform(x, Ear.RATE)
            while (s.isReady(st)) {
                s.decode(st)
                if (s.getResult(st).keyword.isNotEmpty()) { called = true; s.reset(st) }
            }
        }
        heardMs += x.size * 1000L / Ear.RATE
        workedMs += SystemClock.elapsedRealtime() - t
        if (heardMs >= 10_000) {
            Log.i("WristEar", "detector used ${workedMs * 100 / heardMs}% of the time")
            if (both && workedMs * 100 / heardMs > 45) { both = false; streams.drop(1).forEach { it.release() }; streams = streams.take(1) }
            heardMs = 0; workedMs = 0
        }
        return called
    }

    fun close() { streams.forEach { it.release() }; streams = emptyList() }
}
