package com.wristclaude.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** The picture of the conversation: bars that follow your voice, turn while thinking, and ripple while speaking. */
class OrbView(c: Context, private val look: Look) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private var loud = 0f
    private val born = SystemClock.uptimeMillis()

    override fun onDraw(k: Canvas) {
        val st = Talk.state
        val t = (SystemClock.uptimeMillis() - born) / 1000f
        val r = min(width, height) / 2f * (0.62f + 0.38f * look.size)
        val cx = width / 2f
        val cy = height / 2f
        val aim = when (st) {
            Talk.State.LISTENING -> 0.25f + Ear.level * 1.1f
            Talk.State.THINKING -> 0.35f
            Talk.State.SPEAKING -> 0.55f + 0.35f * sin(t * 9f) * sin(t * 3.7f)
            else -> 0.2f
        }.coerceIn(0.12f, 1f)
        loud += (aim - loud) * 0.44f   // at 30 frames a second
        if (look.glow > 0.01f) {
            val g = r * (0.75f + 0.45f * loud * look.motion + 0.1f)
            glow.shader = RadialGradient(cx, cy, g, intArrayOf(Look.alpha(look.accent, 0.55f * look.glow), Look.alpha(look.accent, 0.16f * look.glow), Look.alpha(look.accent, 0f)),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            k.drawCircle(cx, cy, g, glow)
        }
        val n = 5
        val w = r * 0.13f
        p.color = look.accent
        p.strokeWidth = w
        p.strokeCap = Paint.Cap.ROUND
        for (i in 0 until n) {
            val far = 1f - kotlin.math.abs(i - 2) * 0.24f
            val sway = when (st) {
                Talk.State.IDLE -> 1f
                Talk.State.THINKING -> 0.4f + 0.9f * (0.5f + 0.5f * sin(t * 5f - i * 0.9f)) * (0.4f + look.motion)
                else -> 1f + 0.35f * look.motion * sin(t * (7f + i) + i * PI.toFloat() * 0.6f)
            }
            val h = r * (0.12f + 0.62f * loud * far * sway).coerceIn(0.05f, 0.8f)
            val x = cx + (i - 2) * w * 2.1f
            k.drawLine(x, cy - h, x, cy + h, p)
        }
        // Still when nothing is going on, so the picture costs no battery.
        if (st != Talk.State.IDLE || kotlin.math.abs(aim - loud) > 0.01f) postInvalidateDelayed(33)
    }
}
