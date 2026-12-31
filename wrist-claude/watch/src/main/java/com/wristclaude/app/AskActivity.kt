package com.wristclaude.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageInstaller
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.min
import kotlin.math.roundToInt

/** The one screen. Opening it with a button starts listening at once. */
class AskActivity : Activity() {
    companion object { const val SHOW = "com.wristclaude.app.SHOW" }

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var look: Look
    private lateinit var scroll: ScrollView
    private lateinit var orb: OrbView
    private lateinit var status: TextView
    private lateinit var asked: TextView
    private lateinit var told: TextView
    private lateinit var wake: TextView
    private lateinit var update: TextView
    private var made = ""
    private var installing = false
    private var shown = ""
    private val redraw = { show() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Talk.setUp(this)
        build()
        if (b == null) began(intent)
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        setIntent(i)
        began(i)
    }

    private fun began(i: Intent) {
        if (i.action == SHOW) return
        if (i.action == Updater.STATUS) { if (installing) installed(i); return }
        if (!Talk.mayHear(this)) allow() else if (Talk.state != Talk.State.LISTENING) Talk.start()
    }

    private fun allow() {
        val want = arrayListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) want.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(want.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<String>, r: IntArray) {
        if (Talk.mayHear(this)) Talk.start() else show()
        Link.report(this)
    }

    override fun onStart() {
        super.onStart()
        if (made != stamp()) build()
        Talk.screens.add(redraw)
        // Now that the app is on screen, "Hey Claude" is allowed to start if it couldn't before.
        if (Store.wake(this)) { if (Store.str(this, "problem").startsWith("Open Wrist")) Store.set(this, "problem", ""); EarService.sync(this) }
        show()
    }

    override fun onStop() {
        Talk.screens.remove(redraw)
        super.onStop()
    }

    private fun stamp() = Look(this).let { "${it.accent} ${it.bg} ${it.solid} ${it.glow} ${it.motion} ${it.size} ${it.text}" }

    private fun build() {
        look = Look(this)
        made = stamp()
        val m = resources.displayMetrics
        val w = min(m.widthPixels, m.heightPixels)
        // Text stays inside the round edge.
        val side = (w * 0.12f).toInt()
        scroll = ScrollView(this)
        scroll.setBackgroundColor(Look.alpha(look.bg, look.solid))
        scroll.isVerticalScrollBarEnabled = false
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.setPadding(side, (w * 0.09f).toInt(), side, (w * 0.3f).toInt())
        scroll.addView(col)
        orb = OrbView(this, look)
        orb.contentDescription = "Talk to Claude"
        orb.setOnClickListener { press() }
        col.addView(orb, LinearLayout.LayoutParams((w * 0.5f).toInt(), (w * 0.46f).toInt()))
        status = text(13f, 0.75f)
        status.setOnClickListener { press() }
        col.addView(status)
        val big = 13f + look.text * 9f
        asked = text(big - 1.5f, 0.7f)
        asked.setPadding(dp(6), dp(6), dp(6), 0)   // it often sits where the round edge is narrow
        col.addView(asked)
        told = text(big, 1f)
        told.setPadding(0, dp(6), 0, dp(6))
        told.setOnClickListener { if (Talk.state == Talk.State.SPEAKING) Talk.stop() }
        col.addView(told)
        wake = pill { flipWake() }
        col.addView(wake)
        col.addView(pill { Talk.fresh(); scroll.scrollTo(0, 0) }.also { it.text = "New conversation" })
        update = pill { check() }
        update.text = "Check for update"
        col.addView(update)
        val v = text(11f, 0.6f)
        v.text = "Build ${Updater.mine(this)}"
        v.setPadding(0, dp(10), 0, 0)
        col.addView(v)
        setContentView(scroll)
        // The turning ring scrolls whatever has focus.
        scroll.isFocusableInTouchMode = true
        scroll.requestFocus()
    }

    private fun press() { if (!Talk.mayHear(this)) allow() else Talk.tap() }

    private fun flipWake() {
        if (!Talk.mayHear(this)) { allow(); return }
        Store.setWake(this, !Store.wake(this))
        Store.set(this, "problem", "")
        EarService.sync(this)
        Link.report(this)
        show()
    }

    private fun show() {
        val s = Talk.state
        status.text = when {
            Talk.note.isNotEmpty() -> Talk.note
            s == Talk.State.LISTENING -> "Listening"
            s == Talk.State.THINKING -> "Thinking"
            s == Talk.State.SPEAKING -> "Tap to stop"
            !Talk.mayHear(this) -> "Tap to allow the microphone"
            else -> "Tap to talk"
        }
        asked.text = Talk.question
        asked.visibility = if (Talk.question.isEmpty()) View.GONE else View.VISIBLE
        told.text = Talk.answer
        told.visibility = if (Talk.answer.isEmpty()) View.GONE else View.VISIBLE
        wake.text = if (Store.wake(this)) "\"Hey Claude\" is on" else "Turn on \"Hey Claude\""
        wake.background = round(if (Store.wake(this)) look.accent else Look.alpha(look.ink, 0.16f))
        wake.setTextColor(if (Store.wake(this)) Look.ink(look.accent) else look.ink)
        if (Talk.question != shown) {
            shown = Talk.question
            scroll.post { scroll.smoothScrollTo(0, if (shown.isEmpty()) 0 else maxOf(0, status.top - scroll.height / 14)) }
        }
        val busy = s != Talk.State.IDLE
        if (busy) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        orb.invalidate()
    }

    // ---- updates

    private fun check() {
        if (installing) return
        update.text = "Checking…"
        Thread {
            val latest = Updater.latest()
            ui.post {
                if (latest < 0) update.text = "Couldn't reach GitHub. Try again"
                else if (latest <= Updater.mine(this)) update.text = "You're up to date"
                else { update.text = "Install update"; update.setOnClickListener { install() } }
            }
        }.start()
    }

    private fun install() {
        if (installing) return
        if (!packageManager.canRequestPackageInstalls() && !Updater.askPermission(this)) {
            update.text = "Not allowed yet: run the install step from the phone app again"
            return
        }
        if (!packageManager.canRequestPackageInstalls()) return
        installing = true
        Thread {
            try { Updater.install(this) { m -> ui.post { update.text = m } } }
            catch (e: Exception) { ui.post { installing = false; update.text = "Download failed. Try again" } }
        }.start()
    }

    @Suppress("DEPRECATION")
    private fun installed(i: Intent) {
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let { startActivity(it) }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> { installing = false; update.text = "Didn't install. Try again" }
        }
    }

    // ---- small view helpers

    private fun text(sp: Float, strong: Float) = TextView(this).also {
        it.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        it.setTextColor(Look.alpha(look.ink, strong))
        it.gravity = Gravity.CENTER
        if (look.solid < 0.6f) it.setShadowLayer(5f, 0f, 1f, 0xCC000000.toInt())
        it.layoutParams = LinearLayout.LayoutParams(-1, -2)
    }

    private fun pill(tap: () -> Unit) = text(13f, 1f).also {
        it.typeface = Typeface.DEFAULT_BOLD
        it.background = round(Look.alpha(look.ink, 0.16f))
        it.minHeight = dp(44)
        it.setPadding(dp(10), dp(6), dp(10), dp(6))
        (it.layoutParams as LinearLayout.LayoutParams).topMargin = dp(8)
        it.setOnClickListener { tap() }
    }

    private fun round(c: Int) = GradientDrawable().also { it.setColor(c); it.cornerRadius = dp(22).toFloat() }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()
}
