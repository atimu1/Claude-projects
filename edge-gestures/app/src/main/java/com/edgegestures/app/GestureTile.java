package com.edgegestures.app;

import android.content.ComponentName;
import android.content.Context;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick Settings tile: turns the edge gestures on or off from the swipe-down menu. */
public class GestureTile extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        draw();
    }

    @Override
    public void onClick() {
        super.onClick();
        Store s = new Store(this);
        s.setPaused(!s.paused());
        draw();
    }

    private void draw() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean on = !new Store(this).paused();
        t.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel("Edge gestures");
        t.updateTile();
    }

    static void refresh(Context c) {
        try {
            TileService.requestListeningState(c, new ComponentName(c, GestureTile.class));
        } catch (RuntimeException ignored) { }
    }
}
