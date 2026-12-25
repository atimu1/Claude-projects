package com.chinesereader.wear;

import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.WearableListenerService;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.List;

import androidx.wear.tiles.TileService;

/** Receives the Gemini key and word list sent from the phone app. */
public class SyncService extends WearableListenerService {
    @Override
    public void onMessageReceived(MessageEvent e) {
        if (!"/cr/sync".equals(e.getPath())) return;
        try {
            JSONObject o = new JSONObject(new String(e.getData(), StandardCharsets.UTF_8));
            Store st = new Store(this);
            if (o.has("key")) st.setKey(o.optString("key"));
            if (o.has("model")) st.setModel(o.optString("model"));
            JSONArray a = o.optJSONArray("words");
            if (a != null && a.length() > 0) {
                Dict.load(this);
                List<Store.Word> list = st.words();
                for (int i = 0; i < a.length(); i++) {
                    JSONObject w = a.getJSONObject(i);
                    String h = w.optString("w").trim();
                    if (h.isEmpty()) continue;
                    String p = w.optString("p"), en = w.optString("e");
                    if (p.isEmpty() || en.isEmpty()) {
                        Dict.Hit hit = Dict.lookup(h);
                        if (hit != null) {
                            if (p.isEmpty()) p = hit.p;
                            if (en.isEmpty()) en = hit.shortDef();
                        }
                    }
                    Store.Word found = null;
                    for (Store.Word x : list) if (x.w.equals(h)) { found = x; break; }
                    if (found == null) list.add(new Store.Word(h, p, en));
                    else { found.known = false; if (!p.isEmpty()) found.p = p; if (!en.isEmpty()) found.e = en; }
                }
                st.saveWords(list);
            }
            Reminders.schedule(this);
            try { TileService.getUpdater(this).requestUpdate(WordTile.class); } catch (Exception ignored) { }
        } catch (Exception ignored) { }
    }
}
