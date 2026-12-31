package com.wristclaude.app

import android.content.Context
import android.os.SystemClock
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Test only: plays files/say.pcm (16 kHz, 16 bit) as if someone spoke, with a little hiss the rest of the time. */
class Mic(c: Context) {
    private val f = File(c.filesDir, "say.pcm")
    private var pcm = ShortArray(0)
    private var at = 0
    private var next = SystemClock.elapsedRealtime()
    private val rnd = java.util.Random(1)

    fun read(b: ShortArray, n: Int): Int {
        next += n * 1000L / Ear.RATE
        val wait = next - SystemClock.elapsedRealtime()
        if (wait > 0) Thread.sleep(wait)
        if (at >= pcm.size && f.exists()) {
            val x = f.readBytes(); f.delete()
            pcm = ShortArray(x.size / 2).also { ByteBuffer.wrap(x).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
            at = 0
            android.util.Log.i("WristEar", "test sound starts")
        }
        for (i in 0 until n) b[i] = ((if (at < pcm.size) pcm[at++].toInt() else 0) + rnd.nextGaussian() * 25).toInt().coerceIn(-32768, 32767).toShort()
        return n
    }

    fun close() {}
}
