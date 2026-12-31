package com.wristclaude.app

import android.content.Context
import android.content.SharedPreferences
import com.google.android.gms.wearable.DataMap

/** Everything remembered on the watch: settings sent by the phone app, and what the watch reports back. */
object Store {
    fun p(c: Context): SharedPreferences = c.applicationContext.getSharedPreferences("s", Context.MODE_PRIVATE)

    fun str(c: Context, k: String, d: String = ""): String = p(c).getString(k, d) ?: d
    fun int(c: Context, k: String, d: Int): Int = p(c).getInt(k, d)
    fun flag(c: Context, k: String, d: Boolean): Boolean = p(c).getBoolean(k, d)
    fun long(c: Context, k: String): Long = p(c).getLong(k, 0)

    fun set(c: Context, k: String, v: Any) {
        val e = p(c).edit()
        when (v) {
            is String -> e.putString(k, v)
            is Int -> e.putInt(k, v)
            is Boolean -> e.putBoolean(k, v)
            is Long -> e.putLong(k, v)
        }
        e.apply()
    }

    fun wake(c: Context) = flag(c, "wake", false)

    /** Turns "Hey Claude" on or off, with the time it should turn itself off (0 = stays on). */
    fun setWake(c: Context, on: Boolean) {
        val h = int(c, "wake_hours", 3)
        p(c).edit().putBoolean("wake", on)
            .putLong("wake_until", if (on && h > 0) System.currentTimeMillis() + h * 3_600_000L else 0L).apply()
    }

    /** Settings from the phone. Its wake switch only counts when it was really touched there. */
    fun take(c: Context, m: DataMap): Boolean {
        val e = p(c).edit()
        for (k in m.keySet()) {
            if (k == "wake" || k == "wake_at") continue
            when (val v: Any? = m.get(k)) {
                is String -> e.putString(k, v)
                is Int -> e.putInt(k, v)
                is Boolean -> e.putBoolean(k, v)
            }
        }
        e.commit()
        val at = m.getLong("wake_at", 0)
        if (at <= long(c, "wake_at")) return false
        set(c, "wake_at", at)
        setWake(c, m.getBoolean("wake", false))
        return true
    }
}
