package cn.tingye.wakeup;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.app.Activity;
import android.app.Instrumentation;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.LocalTime;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/**
 * Opt-in test on an isolated emulator. The ordinary test suite never opens a microphone.
 * Exercises the actual service after the launching Activity is gone, without changing the
 * device clock. The optional audio path accepts only the emulator's normal microphone input.
 */
@RunWith(AndroidJUnit4.class)
public final class ServiceWindowTest {
    private final Instrumentation instr = InstrumentationRegistry.getInstrumentation();
    private final Context context = instr.getTargetContext();

    private void awaitMain(String label, int seconds, BooleanSupplier condition) {
        long until = SystemClock.elapsedRealtime() + seconds * 1000L;
        AtomicBoolean done = new AtomicBoolean();
        do {
            instr.runOnMainSync(() -> done.set(condition.getAsBoolean()));
            if (done.get()) return;
            SystemClock.sleep(120);
        } while (SystemClock.elapsedRealtime() < until);
        fail(label);
    }

    private void report(String text) {
        Bundle b = new Bundle();
        b.putString("progress", text);
        instr.sendStatus(2, b);
    }

    private static ListeningWindow window(boolean includeNow) {
        int minute = LocalTime.now().toSecondOfDay() / 60;
        return new ListeningWindow((minute + (includeNow ? 1380 : 60)) % 1440,
                (minute + 180) % 1440);
    }

    private boolean waiting() {
        MonitorService.Session s = MonitorService.active();
        return s != null && s.timed && s.mode == MonitorService.Mode.WAITING
                && s.input == null && s.start == 0;
    }

    private boolean capturing() {
        MonitorService.Session s = MonitorService.active();
        return s != null && s.input != null && s.start != 0 &&
                (s.mode == MonitorService.Mode.LISTENING || s.input.health() == Microphone.Health.MUTED);
    }

    private boolean hasMode(MonitorService.Mode mode) {
        MonitorService.Session s = MonitorService.active();
        return s != null && s.mode == mode && s.input == null && s.rings == 1;
    }

    private void sendQuietFromNotification() throws Exception {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        long until = SystemClock.elapsedRealtime() + 12000;
        do {
            for (StatusBarNotification posted : nm.getActiveNotifications()) {
                Notification n = posted.getNotification();
                if (!Notification.CATEGORY_ALARM.equals(n.category) || n.actions == null) continue;
                for (Notification.Action action : n.actions) {
                    if (AppLanguage.localized(context).getString(R.string.awake).contentEquals(action.title)) {
                        PendingIntent button = action.actionIntent;
                        button.send();
                        return;
                    }
                }
            }
            SystemClock.sleep(150);
        } while (SystemClock.elapsedRealtime() < until);
        fail("The alarm notification was not actionable");
    }

    @Test public void timedServiceGatesInputAfterActivityCloses() throws Exception {
        Bundle args = InstrumentationRegistry.getArguments();
        assumeTrue("Isolated emulator test requires -e testWindow yes",
                "yes".equals(args.getString("testWindow")));
        assumeTrue(Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"));
        assertTrue(context.getPackageName().endsWith(".debug"));
        assertEquals(PackageManager.PERMISSION_GRANTED,
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO));
        Preferences prefs = new Preferences(context);
        assertFalse("Please use a clean emulator", prefs.armed());
        boolean wasTimed = prefs.timed();
        Rule oldRule = prefs.rule();
        ListeningWindow oldWindow = prefs.window();
        int oldLength = prefs.ringSeconds();
        prefs.schedule(true, window(false));
        prefs.ringSeconds(180);
        prefs.save(Rule.DEFAULT);
        Activity activity = instr.startActivitySync(new Intent(context, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            awaitMain("No visible activity", 30, activity::hasWindowFocus);
            instr.runOnMainSync(() -> MonitorService.command(activity, MonitorService.START));
            awaitMain("Not waiting", 30, this::waiting);
            assertTrue(prefs.armed());
            instr.runOnMainSync(activity::finish);
            awaitMain("Activity did not finish", 30, activity::isDestroyed);
            report("STANDBY_NO_RECORDER");
            prefs.schedule(true, window(true));
            instr.runOnMainSync(MonitorService::recheckWindow);
            awaitMain("AudioRecord did not deliver frames", 60, this::capturing);
            report("BACKGROUND_CAPTURE");
            if ("yes".equals(args.getString("testAudio"))) {
                report("AWAITING_EMULATOR_AUDIO");
                awaitMain("Expected qualifying audio on emulator input", 90,
                        () -> hasMode(MonitorService.Mode.RINGING));
                report("ONE_TRIGGER_RECORDER_CLOSED");
                sendQuietFromNotification();
                awaitMain("Notification did not stop ringing", 20, () -> hasMode(MonitorService.Mode.REST));
                report("ALARM_STOPPED");
                awaitMain("Automatic recovery failed", 70, this::capturing);
                report("CAPTURE_RESUMED");
            }
            prefs.schedule(true, window(false));
            instr.runOnMainSync(MonitorService::recheckWindow);
            awaitMain("Did not close microphone outside window", 20, this::waiting);
            report("BACK_TO_STANDBY");
        } finally {
            instr.runOnMainSync(() -> {
                if (!activity.isFinishing()) activity.finish();
                MonitorService.command(context, MonitorService.STOP);
            });
            awaitMain("Service did not stop", 20, () -> MonitorService.active() == null);
            prefs.schedule(wasTimed, oldWindow);
            prefs.save(oldRule);
            prefs.ringSeconds(oldLength);
        }
        assertFalse(prefs.armed());
    }
}
