package cn.tingye.wakeup;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Bounded local event metadata. No microphone data, levels or music names. */
final class NightHistory {
    private static final int KEEP = 7;
    private final SharedPreferences store;

    NightHistory(Context context) {
        store = context.getSharedPreferences("nights", Context.MODE_PRIVATE);
    }

    boolean enabled() { return store.getBoolean("enabled", true); }

    void setEnabled(boolean on) {
        SharedPreferences.Editor edit = store.edit().putBoolean("enabled", on);
        if (!on) edit.remove("items");
        edit.apply();
    }

    void clear() { store.edit().remove("items").apply(); }

    JSONArray all() {
        try { return new JSONArray(store.getString("items", "[]")); }
        catch (JSONException corrupt) { return new JSONArray(); }
    }

    void start(long session) {
        if (!enabled()) return;
        try {
            JSONArray previous = all();
            JSONArray next = new JSONArray().put(new JSONObject().put("start", session));
            for (int i = 0; i < Math.min(KEEP - 1, previous.length()); i++) {
                next.put(previous.get(i));
            }
            store.edit().putString("items", next.toString()).apply();
        } catch (JSONException ignored) { }
    }

    void triggered(long session) {
        update(session, "ring");
    }

    void interrupted(long session) {
        update(session, "interruption");
    }

    void end(long session) {
        update(session, "end");
    }

    private void update(long session, String type) {
        if (!enabled()) return;
        JSONArray sessions = all();
        JSONObject item = sessions.optJSONObject(0);
        if (item == null || item.optLong("start") != session) return;
        try {
            long now = System.currentTimeMillis();
            if ("ring".equals(type)) {
                JSONArray rings = item.optJSONArray("rings");
                if (rings == null) rings = new JSONArray();
                rings.put(now);
                if (rings.length() > 30) rings.remove(0);
                item.put("rings", rings);
                item.put("count", item.optInt("count") + 1);
            } else {
                item.put(type, now);
            }
            store.edit().putString("items", sessions.toString()).apply();
        } catch (JSONException ignored) { }
    }
}
