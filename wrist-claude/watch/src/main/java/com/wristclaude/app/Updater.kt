package com.wristclaude.app

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Checks the GitHub release for a newer watch build and installs it in place. */
object Updater {
    private const val BASE = "https://github.com/atimu1/Claude-projects/releases/download/wrist-claude/"
    const val STATUS = "com.wristclaude.app.INSTALL_STATUS"

    fun mine(c: Context): Int = c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode.toInt()

    /** Blocking. -1 when it can't be reached. */
    fun latest(): Int = try {
        open(null, "version.txt").let { h -> try { h.inputStream.bufferedReader().readLine().trim().toInt() } finally { h.disconnect() } }
    } catch (e: Exception) { -1 }

    fun askPermission(a: Activity): Boolean = try {
        a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.packageName)))
        true
    } catch (e: Exception) { false }

    /** Blocking. Asks for Wi-Fi first: over Bluetooth this download takes many minutes. */
    fun install(a: Activity, say: (String) -> Unit) {
        say("Getting ready…")
        val cm = a.getSystemService(ConnectivityManager::class.java)
        var net: Network? = null
        val got = CountDownLatch(1)
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(n: Network) { net = n; got.countDown() }
        }
        cm.requestNetwork(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), cb)
        try {
            got.await(12, TimeUnit.SECONDS)
            val pi = a.packageManager.packageInstaller
            val sp = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            if (Build.VERSION.SDK_INT >= 31) sp.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            val id = pi.createSession(sp)
            try {
                pi.openSession(id).use { s ->
                    val h = open(net, "WristClaudeWatch.apk")
                    try {
                        val total = h.contentLengthLong
                        s.openWrite("update.apk", 0, if (total > 0) total else -1).use { out ->
                            h.inputStream.use { inp ->
                                val buf = ByteArray(32768)
                                var done = 0L
                                var pct = -1
                                while (true) {
                                    val n = inp.read(buf)
                                    if (n <= 0) break
                                    out.write(buf, 0, n)
                                    done += n
                                    val p = if (total > 0) (done * 100 / total).toInt() else -1
                                    if (p != pct) { pct = p; say("Downloading $p%") }
                                }
                            }
                            s.fsync(out)
                        }
                    } finally { h.disconnect() }
                    say("Installing…")
                    s.commit(PendingIntent.getActivity(a, 7, Intent(a, AskActivity::class.java).setAction(STATUS),
                        PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)).intentSender)
                }
            } catch (e: Exception) { pi.abandonSession(id); throw e }
        } finally { cm.unregisterNetworkCallback(cb) }
    }

    private fun open(n: Network?, file: String): HttpURLConnection {
        val u = URL(BASE + file)
        val h = (n?.openConnection(u) ?: u.openConnection()) as HttpURLConnection
        h.connectTimeout = 15000
        h.readTimeout = 30000
        h.useCaches = false
        return h
    }
}
