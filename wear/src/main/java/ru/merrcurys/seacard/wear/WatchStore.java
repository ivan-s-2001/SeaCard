package ru.merrcurys.seacard.wear;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import ru.merrcurys.seacard.watchcommon.WatchPayload;

public final class WatchStore {
    private static final String PREFS="static_watch_cards", KEY="snapshot";
    private WatchStore() {}
    public static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
    }
    public static WatchPayload read(Context context) {
        try {
            String saved=prefs(context).getString(KEY,null);
            return saved==null?null:WatchPayload.decode(Base64.decode(saved,Base64.NO_WRAP));
        } catch(Exception e) { return null; }
    }
    public static synchronized WatchPayload accept(Context context,byte[] encoded) {
        try {
            WatchPayload next=WatchPayload.decode(encoded);
            WatchPayload old=read(context);
            if(old!=null && next.version<old.version) return null;
            if(old!=null && next.version==old.version) {
                // Duplicate delivery is idempotent and can still be acknowledged.
                return old;
            }
            boolean saved=prefs(context).edit().putString(KEY,Base64.encodeToString(encoded,Base64.NO_WRAP)).commit();
            return saved?next:null;
        }catch(Exception e){return null;}
    }
}
