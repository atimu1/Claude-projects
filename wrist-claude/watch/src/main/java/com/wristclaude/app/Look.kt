package com.wristclaude.app

import android.content.Context

/** Colors and effects, chosen in the phone app's FX tab. */
class Look(c: Context) {
    val accent = Store.int(c, "accent", 0xFFE8A15C.toInt())
    val bg = Store.int(c, "watch_bg", 0xFF17131F.toInt())
    /** 0 = the watch face shows fully, 1 = solid. */
    val solid = Store.int(c, "watch_opacity", 100) / 100f
    val glow = Store.int(c, "fx_glow", 60) / 100f
    val motion = Store.int(c, "fx_motion", 60) / 100f
    val size = Store.int(c, "fx_size", 50) / 100f
    val text = Store.int(c, "fx_text", 40) / 100f
    val ink = if (solid < 0.6f) 0xFFFFFFFF.toInt() else ink(bg)

    companion object {
        private fun light(c: Int) = 0.2126 * (c shr 16 and 255) + 0.7152 * (c shr 8 and 255) + 0.0722 * (c and 255) > 150
        fun ink(bg: Int) = if (light(bg)) 0xFF1F2933.toInt() else 0xFFF6F3F0.toInt()
        fun alpha(c: Int, a: Float) = (a.coerceIn(0f, 1f) * 255).toInt() shl 24 or (c and 0xFFFFFF)
    }
}
