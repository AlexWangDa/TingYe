package cn.tingye.wakeup;

import android.content.Context;
import android.content.SharedPreferences;

final class Preferences {
    final SharedPreferences store;

    Preferences(Context context) {
        store = context.getSharedPreferences("night", Context.MODE_PRIVATE);
    }

    boolean timed() { return store.getBoolean("timed", true); }

    boolean armed() { return timed() && store.getBoolean("armed", false); }

    void setArmed(boolean active) { store.edit().putBoolean("armed", active).apply(); }

    ListeningWindow window() {
        int start = store.getInt("beginMinute", ListeningWindow.DEFAULT_START);
        int end = store.getInt("endMinute", ListeningWindow.DEFAULT_END);
        return new ListeningWindow(start, end);
    }

    void schedule(boolean timed, ListeningWindow window) {
        store.edit().putBoolean("timed", timed).putInt("beginMinute", window.start)
                .putInt("endMinute", window.end).apply();
    }

    Rule rule() {
        return new Rule(store.getInt("times", Rule.DEFAULT.times),
                store.getInt("seconds", Rule.DEFAULT.seconds),
                store.getInt("sensitivity", Rule.DEFAULT.sensitivity));
    }

    void save(Rule r) {
        store.edit().putInt("times", r.times).putInt("seconds", r.seconds)
                .putInt("sensitivity", r.sensitivity).apply();
    }

    boolean vibrate() { return store.getBoolean("vibrate", false); }

    void vibrate(boolean on) { store.edit().putBoolean("vibrate", on).apply(); }

    boolean lockScreenAlarm() { return store.getBoolean("lockScreenAlarm", false); }

    void lockScreenAlarm(boolean on) { store.edit().putBoolean("lockScreenAlarm", on).apply(); }

    boolean gradual() { return store.getBoolean("gradual", true); }

    void gradual(boolean on) { store.edit().putBoolean("gradual", on).apply(); }

    int ringSeconds() { return store.getInt("ringSeconds", 60); }

    void ringSeconds(int value) { store.edit().putInt("ringSeconds", value).apply(); }
}
