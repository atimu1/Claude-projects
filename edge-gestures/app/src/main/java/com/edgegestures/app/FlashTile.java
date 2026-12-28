package com.edgegestures.app;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick Settings tile for the flashlight. */
public class FlashTile extends TileService {
    @Override
    public void onStartListening() {
        super.onStartListening();
        Torch.init(this);
        draw(Torch.on);
    }

    @Override
    public void onClick() {
        super.onClick();
        draw(!Torch.on);
        Torch.toggle(this);
    }

    private void draw(boolean on) {
        Tile t = getQsTile();
        if (t == null) return;
        t.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel("PyroPhone light");
        t.updateTile();
    }
}
