package com.wristclaude.app;

import com.google.android.gms.wearable.DataEvent;
import com.google.android.gms.wearable.DataEventBuffer;
import com.google.android.gms.wearable.DataMapItem;
import com.google.android.gms.wearable.WearableListenerService;

public class FromWatch extends WearableListenerService {
    @Override
    public void onDataChanged(DataEventBuffer all) {
        for (DataEvent e : all) {
            if (e.getType() == DataEvent.TYPE_CHANGED && "/status".equals(e.getDataItem().getUri().getPath())) {
                Watch.took(this, DataMapItem.fromDataItem(e.getDataItem()).getDataMap());
            }
        }
    }
}
