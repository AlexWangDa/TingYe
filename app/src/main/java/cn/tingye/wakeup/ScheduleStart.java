package cn.tingye.wakeup;

import android.app.KeyguardManager;
import android.content.Context;
import android.media.AudioManager;
import android.os.PowerManager;

/** Main-thread state for one visit, shared by the home and settings screens. */
final class ScheduleStart {
    private static int visiblePages;
    private static boolean pending = true;
    private static boolean paused;

    private ScheduleStart() { }

    static boolean locked(Context context) {
        return !context.getSystemService(PowerManager.class).isInteractive()
                || context.getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    static void enteredPage() { visiblePages++; }

    static void leftPage(NightActivity page) {
        // Navigating between pages, rotating and turning the screen off must not undo a pause.
        if (--visiblePages == 0 && !page.isChangingConfigurations()
                && (page.isFinishing() || !locked(page))) nextVisit();
    }

    static void nextVisit() {
        paused = false;
        pending = true;
    }

    static void pause() {
        paused = true;
        pending = false;
    }

    static boolean paused() { return paused; }

    static boolean pending() { return pending; }

    static void handled() {
        pending = false;
        paused = false;
    }

    static boolean ready(Context context, WakeAlerts.Access access) {
        return access.microphone && !access.muted && access.status && access.alarms
                && context.getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_ALARM) > 0;
    }
}
