package ru.merrcurys.seacard.watchcommon;

import org.json.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

public final class WatchPayload {
    public static final String PATH = "/seacard/static-cards/v1";
    public static final String ACK_PATH = "/seacard/watch-ack/v1";
    public static final String KEY = "snapshot";
    public static final int MAX_BYTES = 80000, MAX_CARDS = 100;
    public final long version;
    public final List<WatchCard> cards;
    public WatchPayload(long version, List<WatchCard> cards) {
        if (version <= 0 || cards.size() > MAX_CARDS) throw new IllegalArgumentException("Invalid snapshot");
        HashSet<Long> ids = new HashSet<>();
        for (WatchCard c : cards) if (!ids.add(c.id)) throw new IllegalArgumentException("Duplicate card");
        this.version = version;
        this.cards = Collections.unmodifiableList(new ArrayList<>(cards));
    }
    public byte[] encode() throws JSONException {
        JSONArray array = new JSONArray();
        for (WatchCard c : cards)
            array.put(new JSONObject().put("id",c.id).put("name",c.name).put("code",c.code).put("type",c.type));
        byte[] bytes = new JSONObject().put("schema",1).put("revision",version).put("cards",array)
            .toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("Cards too large");
        return bytes;
    }
    public static WatchPayload decode(byte[] bytes) throws JSONException {
        if (bytes == null || bytes.length > MAX_BYTES || bytes.length == 0) throw new IllegalArgumentException("Invalid bytes");
        JSONObject object = new JSONObject(new String(bytes,StandardCharsets.UTF_8));
        if (object.getInt("schema") != 1) throw new IllegalArgumentException("Unknown schema");
        JSONArray array = object.getJSONArray("cards");
        if (array.length() > MAX_CARDS) throw new IllegalArgumentException("Too many cards");
        List<WatchCard> cards = new ArrayList<>();
        for (int i=0;i<array.length();i++) {
            JSONObject c = array.getJSONObject(i);
            cards.add(new WatchCard(c.getLong("id"),c.getString("name"),c.getString("code"),c.getString("type")));
        }
        return new WatchPayload(object.getLong("revision"),cards);
    }
}
