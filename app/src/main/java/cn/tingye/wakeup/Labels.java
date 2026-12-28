package cn.tingye.wakeup;

import android.content.Context;

/** Presentation strings for the platform-independent detection and scheduling rules. */
final class Labels {
    private Labels() { }

    static String window(Context context, ListeningWindow window) {
        return context.getString(window.end < window.start ? R.string.time_next : R.string.time_same,
                ListeningWindow.time(window.start), ListeningWindow.time(window.end));
    }

    static String rule(Context context, Rule rule) {
        return context.getString(R.string.rule_summary, rule.seconds, rule.times);
    }

    static String duration(Context context, ListeningWindow window) {
        int n = (window.end - window.start + 1440) % 1440;
        String hours = n >= 60 ? context.getString(R.string.hours_short, n / 60) : "";
        if (n % 60 == 0) return hours;
        String minutes = context.getString(R.string.minutes_short, n % 60);
        return hours.isEmpty() ? minutes : hours + " " + minutes;
    }
}
