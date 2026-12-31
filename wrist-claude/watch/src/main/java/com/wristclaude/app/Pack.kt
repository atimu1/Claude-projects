package com.wristclaude.app

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Shrinks a recording about ten times, because the watch often sends it through the phone over slow Bluetooth. */
object Pack {
    /** The file and its name. Falls back to a plain WAV if the watch can't shrink it. */
    fun pack(c: Context, pcm: ShortArray): Pair<ByteArray, String> = try {
        m4a(c, pcm) to "speech.m4a"
    } catch (e: Exception) {
        wav(pcm) to "speech.wav"
    }

    private fun bytes(pcm: ShortArray): ByteArray {
        val b = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.asShortBuffer().put(pcm)
        return b.array()
    }

    fun wav(pcm: ShortArray): ByteArray {
        val data = bytes(pcm)
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + data.size).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(Ear.RATE).putInt(Ear.RATE * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(data.size)
        return ByteArrayOutputStream().apply { write(h.array()); write(data) }.toByteArray()
    }

    private fun m4a(c: Context, pcm: ShortArray): ByteArray {
        val f = File.createTempFile("ask", ".m4a", c.cacheDir)
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, Ear.RATE, 1)
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, 32000)
        fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        var mux: MediaMuxer? = null
        try {
            enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start()
            mux = MediaMuxer(f.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val src = bytes(pcm)
            var at = 0
            var fed = false
            var track = -1
            val info = MediaCodec.BufferInfo()
            val until = System.currentTimeMillis() + 15000
            while (true) {
                check(System.currentTimeMillis() < until)
                if (!fed) {
                    val i = enc.dequeueInputBuffer(5000)
                    if (i >= 0) {
                        val buf = enc.getInputBuffer(i)!!
                        val n = minOf(buf.capacity(), src.size - at)
                        buf.clear()
                        buf.put(src, at, n)
                        val t = at / 2 * 1_000_000L / Ear.RATE
                        at += n
                        fed = at >= src.size
                        enc.queueInputBuffer(i, 0, n, t, if (fed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    }
                }
                val o = enc.dequeueOutputBuffer(info, 5000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = mux.addTrack(enc.outputFormat)
                    mux.start()
                } else if (o >= 0) {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) mux.writeSampleData(track, enc.getOutputBuffer(o)!!, info)
                    enc.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            mux.stop()
            return f.readBytes()
        } finally {
            try { mux?.release() } catch (e: Exception) { }
            enc.release()
            f.delete()
        }
    }
}
