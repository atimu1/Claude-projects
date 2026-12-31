package com.wristclaude.app

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.math.max

/** The real microphone. (The virtual watch test swaps this file for one that plays sound files.) */
class Mic @SuppressLint("MissingPermission") constructor(c: Context) {
    // Room for four seconds, so nothing is lost while the detector loads.
    private val r = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, Ear.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        max(AudioRecord.getMinBufferSize(Ear.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), Ear.RATE * 2 * 4))

    init {
        if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); throw IllegalStateException("busy") }
        r.startRecording()
    }

    fun read(b: ShortArray, n: Int) = r.read(b, 0, n)

    fun close() {
        try { r.stop() } catch (e: Exception) { }
        r.release()
    }
}
