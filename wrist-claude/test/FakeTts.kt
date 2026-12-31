package com.wristclaude.app

import android.media.AudioFormat
import android.speech.tts.*
import android.util.Log

/** Test only: a voice that takes as long as real speech but makes no sound, and writes down what it said. */
class FakeTts : TextToSpeechService() {
    @Volatile private var stop = false
    override fun onIsLanguageAvailable(l: String?, c: String?, v: String?) = TextToSpeech.LANG_COUNTRY_AVAILABLE
    override fun onGetLanguage() = arrayOf("eng", "USA", "")
    override fun onLoadLanguage(l: String?, c: String?, v: String?) = TextToSpeech.LANG_COUNTRY_AVAILABLE
    override fun onStop() { stop = true; Log.i("WristTest", "VOICE stopped") }
    override fun onSynthesizeText(r: SynthesisRequest, cb: SynthesisCallback) {
        stop = false
        Log.i("WristTest", "VOICE says: ${r.charSequenceText}")
        cb.start(16000, AudioFormat.ENCODING_PCM_16BIT, 1)
        val b = ByteArray(3200)
        repeat(r.charSequenceText.length * 60 / 100) { if (stop) return; cb.audioAvailable(b, 0, b.size) }
        cb.done()
    }
}
