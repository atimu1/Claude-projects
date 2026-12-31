package com.wristclaude.app

import android.content.Context
import com.google.android.gms.wearable.*

/** Settings come from the phone app; a short report goes back. */
class Link : WearableListenerService() {
    override fun onDataChanged(all: DataEventBuffer) {
        for (e in all) {
            if (e.type != DataEvent.TYPE_CHANGED || e.dataItem.uri.path != "/settings") continue
            val m = DataMapItem.fromDataItem(e.dataItem).dataMap
            android.os.Handler(mainLooper).post {
                Talk.setUp(applicationContext)
                if (Store.take(applicationContext, m)) { Store.set(applicationContext, "problem", ""); EarService.sync(applicationContext) }
                androidx.wear.tiles.TileService.getUpdater(applicationContext).requestUpdate(AskTile::class.java)
                report(applicationContext)
            }
        }
    }

    override fun onMessageReceived(m: MessageEvent) { if (m.path == "/hello") report(this) }

    companion object {
        fun report(c: Context) {
            try {
                val r = PutDataMapRequest.create("/status")
                r.dataMap.apply {
                    putInt("build", Updater.mine(c))
                    putBoolean("wake", Store.wake(c))
                    putBoolean("mic", Talk.mayHear(c))
                    putBoolean("key", Store.str(c, "claude_key").isNotBlank())
                    putString("problem", Store.str(c, "problem"))
                    putString("last_q", Store.str(c, "last_q"))
                    putString("last_a", Store.str(c, "last_a"))
                    putLong("last_at", Store.long(c, "last_at"))
                    putLong("wake_until", Store.long(c, "wake_until"))
                    putLong("wake_at", Store.long(c, "wake_at"))
                    putLong("at", System.currentTimeMillis())
                }
                Wearable.getDataClient(c.applicationContext).putDataItem(r.asPutDataRequest().setUrgent())
            } catch (e: Exception) { }
        }
    }
}
