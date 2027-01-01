package ru.merrcurys.seacard.wear;

import android.content.Context;
import com.google.android.gms.wearable.*;
import ru.merrcurys.seacard.watchcommon.WatchPayload;

public class SyncListener extends WearableListenerService {
    @Override public void onDataChanged(DataEventBuffer events) {
        for(DataEvent e:events) if(e.getType()==DataEvent.TYPE_CHANGED) receive(this,e.getDataItem());
    }
    static void receive(Context context,DataItem item) {
        if(!WatchPayload.PATH.equals(item.getUri().getPath())) return;
        try {
            byte[] data=DataMapItem.fromDataItem(item).getDataMap().getByteArray(WatchPayload.KEY);
            WatchPayload saved=WatchStore.accept(context,data);
            if(saved==null)return;
            PutDataMapRequest ack=PutDataMapRequest.create(WatchPayload.ACK_PATH);
            ack.getDataMap().putLong("revision",saved.version);
            ack.getDataMap().putInt("count",saved.cards.size());
            Wearable.getDataClient(context).putDataItem(ack.asPutDataRequest().setUrgent());
        } catch(RuntimeException ignored) { /* Never log card data */ }
    }
}
