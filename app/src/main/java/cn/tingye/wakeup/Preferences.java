package cn.tingye.wakeup;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

final class Preferences {
    final SharedPreferences store;

    Preferences(Context context) {
        store = context.getSharedPreferences("night", Context.MODE_PRIVATE);
    }

    boolean timed() { return store.getBoolean("timed", true); }

    boolean armed() { return timed() && store.getBoolean("armed", false); }

    // A temporary stop clears armed, never the user's choice for their next visit.
    boolean autoOpen() { return timed() && store.getBoolean("autoOpen", false); }

    // Keep explicit consent for pre-Android 11 boot starts separate from notification settings.
    boolean bootStart() {
        return Build.VERSION.SDK_INT < 30 && autoOpen() && store.getBoolean("bootStart", false);
    }

    boolean bootReminder() { return store.getBoolean("bootReminder", true); }

    void setArmed(boolean active) { store.edit().putBoolean("armed", active).apply(); }

    ListeningWindow window() {
        int start = store.getInt("beginMinute", ListeningWindow.DEFAULT_START);
        int end = store.getInt("endMinute", ListeningWindow.DEFAULT_END);
        return new ListeningWindow(start, end);
    }

    void schedule(boolean timed, ListeningWindow window) {
        schedule(timed, window, autoOpen(), bootStart(), bootReminder());
    }

    void schedule(boolean timed, ListeningWindow window, boolean automatic,
                  boolean startAfterBoot, boolean remindAfterBoot) {
        store.edit().putBoolean("timed", timed).putInt("beginMinute", window.start)
                .putBoolean("autoOpen", timed && automatic)
                .putBoolean("bootStart", timed && automatic && Build.VERSION.SDK_INT < 30 && startAfterBoot)
                .putBoolean("bootReminder", remindAfterBoot)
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
