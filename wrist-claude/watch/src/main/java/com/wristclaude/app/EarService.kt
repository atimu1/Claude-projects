package com.wristclaude.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.BatteryManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log

/** Keeps the microphone allowed while a conversation is on or "Hey Claude" is waiting, with the notice Android requires. */
class EarService : Service() {
    companion object {
        private const val OFF = "off"
        private var on: EarService? = null

        private fun needed(c: Context) = Store.wake(c) || Talk.state == Talk.State.LISTENING

        /** Puts the microphone in the state everything else asks for. */
        fun sync(c: Context) {
            Talk.setUp(c)
            if (!Talk.mayHear(c)) { Ear.off(); on?.stopSelf(); return }
            if (needed(c) || (on != null && Talk.state != Talk.State.IDLE)) {
                if (on == null) try { c.startForegroundService(Intent(c, EarService::class.java)) } catch (e: Exception) { blocked(c, e) }
                else on!!.ears()
            } else { Ear.off(); on?.stopSelf() }
        }

        private fun blocked(c: Context, e: Exception) {
            Log.w("WristEar", "can't start: ${e.javaClass.simpleName}")
            if (Store.wake(c)) {
                Store.set(c, "problem", "Open Wrist Claude on the watch once so \"Hey Claude\" can start.")
                Link.report(c)
            }
        }

        /** Shows the conversation on the watch. Android allows this from the background when the app is the watch's assistant. */
        fun lightUp(c: Context) {
            try {
                c.startActivity(Intent(c, AskActivity::class.java).setAction(AskActivity.SHOW)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
            } catch (e: Exception) { Log.w("WristEar", "screen: ${e.message}") }
        }
    }

    private val ui = Handler(Looper.getMainLooper())
    private var awake: PowerManager.WakeLock? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Talk.setUp(this)
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i?.action == OFF) Store.setWake(this, false)
        try {
            startForeground(1, notice(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            blocked(this, e)
            stopSelf()
            return START_NOT_STICKY
        }
        on = this
        if (awake == null) awake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wristclaude:ear").apply { setReferenceCounted(false); acquire() }
        ui.removeCallbacks(minute)
        ui.postDelayed(minute, 60_000)
        sync(this)
        Link.report(this)
        return START_STICKY
    }

    private fun ears() {
        // While Claude talks it can still be interrupted with "Hey Claude".
        if (Talk.state != Talk.State.LISTENING) if (Store.wake(this)) Ear.wake(this) else Ear.off()
        getSystemService(NotificationManager::class.java).notify(1, notice())
    }

    /** "Hey Claude" turns itself off after the chosen time, or when the battery runs low. */
    private val minute = object : Runnable {
        override fun run() {
            ui.postDelayed(this, 60_000)
            if (!Store.wake(this@EarService)) return
            val until = Store.long(this@EarService, "wake_until")
            val b = getSystemService(BatteryManager::class.java)
            val low = b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) in 1..15 && !b.isCharging
            if (low || (until > 0 && System.currentTimeMillis() > until)) {
                Store.setWake(this@EarService, false)
                Store.set(this@EarService, "problem", if (low) "\"Hey Claude\" turned off to save the watch's battery." else "")
                sync(this@EarService)
                Link.report(this@EarService)
            }
        }
    }

    private fun notice(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("ear", "Listening", NotificationManager.IMPORTANCE_LOW))
        val wake = Store.wake(this)
        val b = Notification.Builder(this, "ear")
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(if (wake) "Waiting for \"Hey Claude\"" else "Talking with Claude")
            .setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 1, Intent(this, AskActivity::class.java).setAction(AskActivity.SHOW), PendingIntent.FLAG_IMMUTABLE))
        if (wake) b.addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_mic), "Turn off",
            PendingIntent.getForegroundService(this, 2, Intent(this, EarService::class.java).setAction(OFF), PendingIntent.FLAG_IMMUTABLE)).build())
        return b.build()
    }

    override fun onDestroy() {
        on = null
        ui.removeCallbacks(minute)
        if (Ear.mode == Ear.Mode.WAKE) Ear.off()
        awake?.release()
        awake = null
        Link.report(this)
        super.onDestroy()
    }
}
