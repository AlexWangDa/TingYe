package cn.tingye.wakeup;

import static cn.tingye.wakeup.TestViews.find;
import static cn.tingye.wakeup.TestViews.tap;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.AlertDialog;
import android.app.Application;
import android.app.Dialog;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.widget.CompoundButton;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import java.time.LocalTime;
import java.util.List;

/** Tests real Android components with simulated permissions, keyguard and notifications. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26, 29, 30, 31, 33, 34, 35, 36}, qualifiers = "zh-rCN-w360dp-h760dp-normal-port-xxhdpi")
public class ScheduleAndLockTest {
    private Application app;
    private NotificationManager notices;
    private AudioManager audio;
    private KeyguardManager keyguard;
    private Preferences prefs;
    private ListeningWindow daytime;

    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication();
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS);
        notices = app.getSystemService(NotificationManager.class);
        shadowOf(notices).setNotificationsEnabled(true);
        audio = app.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 5, 0);
        keyguard = app.getSystemService(KeyguardManager.class);
        shadowOf(keyguard).setKeyguardLocked(false);
        shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(true);
        prefs = new Preferences(app);
        int minute = LocalTime.now().toSecondOfDay() / 60;
        daytime = new ListeningWindow((minute + 60) % 1440, (minute + 180) % 1440);
        assertFalse(daytime.now().active);
        assertNull(MonitorService.active());
    }

    private void automatic() {
        prefs.schedule(true, daytime, true, false, true);
    }

    private Intent expectCommand(String action) {
        Intent command = shadowOf(app).getNextStartedService();
        assertNotNull(action, command);
        assertEquals(MonitorService.class.getName(), command.getComponent().getClassName());
        assertEquals(action, command.getAction());
        return command;
    }

    private static void confirm(int button) {
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        assertTrue(dialog.isShowing());
        dialog.getButton(button).performClick();
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void explicitOptInSurvivesRotationAndOnlyTakesEffectOnSave() {
        assertFalse(prefs.autoOpen());
        assertFalse(prefs.bootStart());
        prefs.schedule(true, daytime);
        try (var ac = Robolectric.buildActivity(ScheduleActivity.class).setup()) {
            tap(ac.get(), "打开听夜时自动开启");
            String boot = Build.VERSION.SDK_INT < 30 ? "开机后自动开启" : "开机后提醒恢复";
            assertEquals(Build.VERSION.SDK_INT >= 30, ((CompoundButton) find(ac.get(), boot)).isChecked());
            tap(ac.get(), boot);
            ac.recreate();
            assertTrue(((CompoundButton) find(ac.get(), "打开听夜时自动开启")).isChecked());
            assertEquals(Build.VERSION.SDK_INT < 30, ((CompoundButton) find(ac.get(), boot)).isChecked());
            assertFalse(prefs.autoOpen());
            tap(ac.get(), "保存设置");
            assertTrue(prefs.autoOpen());
            assertEquals(Build.VERSION.SDK_INT < 30, prefs.bootStart());
            if (Build.VERSION.SDK_INT >= 30) assertFalse(prefs.bootReminder());
            assertNull(shadowOf(app).getNextStartedService());
        }
        try (var home = Robolectric.buildActivity(MainActivity.class).setup()) {
            expectCommand(MonitorService.START);
            home.windowFocusChanged(false).windowFocusChanged(true);
            home.pause().resume();
            assertNull(shadowOf(app).getNextStartedService());
        }
    }

    @Test public void backingOutKeepsPreviousChoicesAndNeverArmsTheMicrophone() {
        try (var ac = Robolectric.buildActivity(ScheduleActivity.class).setup()) {
            tap(ac.get(), "打开听夜时自动开启");
            tap(ac.get(), "返回");
            assertTrue(ac.get().isFinishing());
        }
        assertFalse(prefs.autoOpen());
        try (var ac = Robolectric.buildActivity(MainActivity.class).setup()) {
            assertNotNull(find(ac.get(), "开启定时监听"));
            assertNull(shadowOf(app).getNextStartedService());
        }
    }

    @Test public void accidentalPermanentDisableCanBeCancelledAndManualModeClearsConsent() {
        automatic();
        try (var ac = Robolectric.buildActivity(ScheduleActivity.class).setup()) {
            tap(ac.get(), "打开听夜时自动开启");
            tap(ac.get(), "保存设置");
            confirm(Dialog.BUTTON_NEGATIVE);
            assertTrue(prefs.autoOpen());
            assertFalse(ac.get().isFinishing());
            tap(ac.get(), "每天按时段监听");
            tap(ac.get(), "保存设置");
            confirm(Dialog.BUTTON_POSITIVE);
            assertFalse(prefs.timed());
            assertFalse(prefs.autoOpen());
            assertFalse(prefs.armed());
            assertFalse(prefs.bootStart());
        }
        prefs.schedule(true, daytime);
        try (var home = Robolectric.buildActivity(MainActivity.class).setup()) {
            assertFalse(prefs.autoOpen());
            assertNull(shadowOf(app).getNextStartedService());
        }
    }

    @Test public void automaticStartWaitsForTheVisibleUnlockedHomeAndGrantedPermissions() {
        automatic();
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO);
        shadowOf(notices).setNotificationsEnabled(false);
        try (var ac = Robolectric.buildActivity(MainActivity.class).setup()) {
            assertNotNull(find(ac.get(), "定时监听未开启"));
            assertNull(shadowOf(ac.get()).getLastRequestedPermission());
            assertNull(shadowOf(app).getNextStartedService());
            ac.pause();
            shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
            ac.resume();
            assertNotNull(find(ac.get(), "通知已关闭"));
            assertNull(shadowOf(app).getNextStartedService());
            ac.pause();
            shadowOf(notices).setNotificationsEnabled(true);
            shadowOf(keyguard).setKeyguardLocked(true);
            ac.resume();
            assertNull(shadowOf(app).getNextStartedService());
            shadowOf(keyguard).setKeyguardLocked(false);
            ac.windowFocusChanged(true);
            expectCommand(MonitorService.START);
            assertNull(shadowOf(app).getNextStartedService());
        }
    }

    @Test public void silentAlarmOrMutedMicNeverShowsASuccessfulAutomaticStart() {
        automatic();
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 0, 0);
        try (var home = Robolectric.buildActivity(MainActivity.class).setup()) {
            assertNotNull(find(home.get(), "闹钟音量为零，点此调整"));
            assertFalse(prefs.armed());
            assertNull(shadowOf(app).getNextStartedService());
            home.pause();
            audio.setStreamVolume(AudioManager.STREAM_ALARM, 5, 0);
            audio.setMicrophoneMute(true);
            home.resume();
            assertTrue(new WakeAlerts.Access(app).muted);
            assertNull(shadowOf(app).getNextStartedService());
            home.pause();
            audio.setMicrophoneMute(false);
            home.resume();
            expectCommand(MonitorService.START);
        }
    }

    @Test public void rebootOnlyRemindsByDefaultAndTapStartsStandbyWithoutCapturing() {
        automatic();
        ScheduleReceiver receiver = new ScheduleReceiver();
        receiver.onReceive(app, new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertNull(shadowOf(app).getNextStartedService());
        assertFalse(prefs.armed());
        Notification reminder = shadowOf(notices).getAllNotifications().get(0);
        assertEquals("点此恢复定时监听", reminder.extras.getString(Notification.EXTRA_TITLE));
        Intent tap = shadowOf(reminder.contentIntent).getSavedIntent();
        assertEquals(MainActivity.class.getName(), tap.getComponent().getClassName());
        assertEquals(ScheduleReceiver.RECOVER, tap.getAction());
        var sc = Robolectric.buildService(MonitorService.class).create();
        try (var home = Robolectric.buildActivity(MainActivity.class, tap).setup()) {
            sc.get().onStartCommand(expectCommand(MonitorService.START), 0, 1);
            MonitorService.Session session = MonitorService.active();
            assertTrue(prefs.armed());
            assertSame(MonitorService.Mode.WAITING, session.mode);
            assertNull(session.input);
            assertEquals(1, shadowOf(notices).getAllNotifications().size());
            home.pause().resume();
            assertNotNull(find(home.get(), "定时待机"));
            assertNull(shadowOf(app).getNextStartedService());
            assertSame(session, MonitorService.active());
        } finally {
            sc.destroy();
        }
    }

    @Test public void bootStartNeedsSeparateConsentAndCannotRunOnModernAndroid() {
        prefs.schedule(true, daytime, true, true, true);
        ScheduleReceiver receiver = new ScheduleReceiver();
        receiver.onReceive(app, new Intent(Intent.ACTION_BOOT_COMPLETED));
        if (Build.VERSION.SDK_INT < 30) {
            assertTrue(prefs.bootStart());
            var sc = Robolectric.buildService(MonitorService.class).create();
            try {
                sc.get().onStartCommand(expectCommand(MonitorService.BOOT_START), 0, 1);
                assertTrue(prefs.armed());
                assertSame(MonitorService.Mode.WAITING, MonitorService.active().mode);
                assertNull(MonitorService.active().input);
            } finally {
                sc.destroy();
            }
        } else {
            assertFalse(prefs.bootStart());
            assertNull(shadowOf(app).getNextStartedService());
            assertEquals(1, shadowOf(notices).getAllNotifications().size());
            prefs.schedule(true, daytime, true, true, false);
            receiver.onReceive(app, new Intent(Intent.ACTION_BOOT_COMPLETED));
            assertTrue(shadowOf(notices).getAllNotifications().isEmpty());
            assertNull(shadowOf(app).getNextStartedService());
        }
    }

    @Test public void noImplicitBootStartAfterDenialClockChangeUpdateOrStaleCommand() {
        prefs.schedule(true, daytime, true, true, true);
        prefs.setArmed(true);
        ScheduleReceiver receiver = new ScheduleReceiver();
        for (String action : List.of(Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_MY_PACKAGE_REPLACED)) {
            receiver.onReceive(app, new Intent(action));
            assertNull(shadowOf(app).getNextStartedService());
        }
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO);
        receiver.onReceive(app, new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertNull(shadowOf(app).getNextStartedService());
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        prefs.schedule(true, daytime, false, false, true);
        var sc = Robolectric.buildService(MonitorService.class).create();
        try {
            sc.get().onStartCommand(new Intent(app, MonitorService.class).setAction(MonitorService.BOOT_START), 0, 2);
            assertNull(MonitorService.active());
        } finally {
            sc.destroy();
        }
    }

    @Test public void confirmPauseStaysOffThroughSettingsAndRotationThenReopensOnce() {
        automatic();
        var sc = Robolectric.buildService(MonitorService.class).create();
        try (var home = Robolectric.buildActivity(MainActivity.class).setup()) {
            sc.get().onStartCommand(expectCommand(MonitorService.START), 0, 1);
            home.pause().resume();
            MonitorService.Session first = MonitorService.active();
            assertSame(MonitorService.Mode.WAITING, first.mode);
            tap(home.get(), "暂停定时监听");
            Intent confirm = shadowOf(home.get()).getNextStartedActivity();
            assertEquals(PauseActivity.class.getName(), confirm.getComponent().getClassName());
            assertNull(shadowOf(app).getNextStartedService());
            home.pause();
            try (var pause = Robolectric.buildActivity(PauseActivity.class, confirm).setup()) {
                tap(pause.get(), "保留定时监听");
                assertNull(shadowOf(app).getNextStartedService());
                assertSame(first, MonitorService.active());
            }
            home.resume();
            tap(home.get(), "暂停定时监听");
            Intent ask = shadowOf(home.get()).getNextStartedActivity();
            home.pause();
            try (var pause = Robolectric.buildActivity(PauseActivity.class, ask).setup()) {
                tap(pause.get(), "确认暂停");
                sc.get().onStartCommand(expectCommand(MonitorService.STOP), 0, 2);
                assertNull(MonitorService.active());
                assertFalse(prefs.armed());
                assertTrue(prefs.autoOpen());
            }
            home.resume();
            assertNotNull(find(home.get(), "定时监听已暂停"));
            assertNull(shadowOf(app).getNextStartedService());
            home.recreate();
            assertNotNull(find(home.get(), "定时监听已暂停"));
            assertNull(shadowOf(app).getNextStartedService());
            home.pause();
            try (var settings = Robolectric.buildActivity(ScheduleActivity.class).setup()) {
                home.stop();
                tap(settings.get(), "保存设置");
                home.restart().resume();
            }
            assertNotNull(find(home.get(), "定时监听已暂停"));
            assertNull(shadowOf(app).getNextStartedService());
            shadowOf(keyguard).setKeyguardLocked(true);
            home.pause().stop();
            shadowOf(keyguard).setKeyguardLocked(false);
            home.restart().resume();
            assertNull(shadowOf(app).getNextStartedService());
            home.pause().stop().restart().resume();
            expectCommand(MonitorService.START);
            assertNull(shadowOf(app).getNextStartedService());
        } finally {
            sc.destroy();
        }
    }

    @Test public void notificationsProtectTheScheduleButNeverDelayQuiet() {
        automatic();
        var sc = Robolectric.buildService(MonitorService.class).create();
        try {
            sc.get().onStartCommand(new Intent(app, MonitorService.class).setAction(MonitorService.START), 0, 1);
            Notification waiting = shadowOf(notices).getNotification(17);
            Notification alarm = WakeAlerts.alarm(app, true, 0);
            for (Notification n : List.of(waiting, alarm)) {
                Notification.Action stop = n.actions[n.actions.length - 1];
                assertEquals("暂停定时监听", stop.title);
                assertTrue(shadowOf(stop.actionIntent).isActivity());
                assertEquals(PauseActivity.class.getName(),
                        shadowOf(stop.actionIntent).getSavedIntent().getComponent().getClassName());
            }
            assertEquals(MonitorService.QUIET, shadowOf(alarm.actions[0].actionIntent).getSavedIntent().getAction());
            assertTrue(prefs.armed());
            assertNull(shadowOf(app).getNextStartedService());
            sc.get().onStartCommand(new Intent(app, MonitorService.class).setAction(MonitorService.STOP), 0, 2);
            try (var stale = Robolectric.buildActivity(PauseActivity.class).setup()) {
                assertTrue(stale.get().isFinishing());
                assertNull(shadowOf(app).getNextStartedService());
            }
        } finally {
            sc.destroy();
        }
    }

    @Test public void lockedAlarmContentAndActionBothQuietWithoutOpeningTheApp() {
        automatic();
        shadowOf(keyguard).setKeyguardLocked(true);
        var sc = Robolectric.buildService(MonitorService.class).create();
        try {
            sc.get().onStartCommand(new Intent(app, MonitorService.class).setAction(MonitorService.START), 0, 1);
            MonitorService.Session session = MonitorService.active();
            // Simulate a currently playing alarm, without constructing a recorder or player.
            session.window = new ListeningWindow(daytime.end, daytime.start);
            session.mode = MonitorService.Mode.RINGING;
            MonitorService.refreshControls();
            for (int id : new int[]{17, 18}) {
                Notification n = shadowOf(notices).getNotification(id);
                assertEquals("正在唤醒 · 点此停铃", n.extras.getString(Notification.EXTRA_TITLE));
                assertEquals(Notification.VISIBILITY_PUBLIC, n.visibility);
                assertEquals(n.actions[0].actionIntent, n.contentIntent);
                assertTrue(shadowOf(n.contentIntent).isService());
                if (Build.VERSION.SDK_INT >= 31) assertFalse(n.actions[0].isAuthenticationRequired());
            }
            Intent quiet = shadowOf(shadowOf(notices).getNotification(18).contentIntent).getSavedIntent();
            assertEquals(MonitorService.QUIET, quiet.getAction());
            assertEquals(MonitorService.class.getName(), quiet.getComponent().getClassName());
            sc.get().onStartCommand(quiet, 0, 2);
            assertSame(MonitorService.Mode.REST, session.mode);
            assertEquals(30, session.remaining());
            assertTrue(prefs.armed());
            assertNull(shadowOf(notices).getNotification(18));
            assertTrue(keyguard.isKeyguardLocked());
            assertNull(shadowOf(app).peekNextStartedActivity());
            sc.get().onStartCommand(quiet, 0, 3);
            assertSame(MonitorService.Mode.REST, session.mode);
            assertNull(session.input);
        } finally {
            sc.destroy();
        }
    }

    @Test public void screenOffUsesQuietEvenWithoutKeyguardAndUnlockedTapGoesHome() {
        WakeAlerts.prepare(app);
        var power = shadowOf(app.getSystemService(PowerManager.class));
        power.setIsInteractive(false);
        Notification off = WakeAlerts.alarm(app, false, 0);
        assertEquals(MonitorService.QUIET, shadowOf(off.contentIntent).getSavedIntent().getAction());
        power.setIsInteractive(true);
        Notification on = WakeAlerts.alarm(app, false, 0);
        assertEquals(MainActivity.class.getName(), shadowOf(on.contentIntent).getSavedIntent().getComponent().getClassName());
        assertEquals(MonitorService.QUIET, shadowOf(on.actions[0].actionIntent).getSavedIntent().getAction());
        assertEquals(MonitorService.STOP, shadowOf(on.actions[2].actionIntent).getSavedIntent().getAction());
    }

    @Test public void lockPreviewCanOnlyDismissItselfAndRecoveryChannelCanBeConfigured() {
        automatic();
        prefs.setArmed(true);
        prefs.lockScreenAlarm(true);
        try (var ac = Robolectric.buildActivity(AlertSettingsActivity.class).setup()) {
            tap(ac.get(), "测试锁屏停铃");
            Notification n = shadowOf(notices).getNotification(WakeAlerts.TEST_ID);
            assertEquals(60000L, n.getTimeoutAfter());
            assertNull(n.fullScreenIntent);
            assertEquals(Notification.VISIBILITY_PUBLIC, n.visibility);
            assertEquals("我醒了", n.actions[0].title);
            assertEquals(n.contentIntent, n.actions[0].actionIntent);
            assertTrue(shadowOf(n.contentIntent).isBroadcast());
            if (Build.VERSION.SDK_INT >= 31) assertFalse(n.actions[0].isAuthenticationRequired());
            Intent test = shadowOf(n.contentIntent).getSavedIntent();
            assertEquals(WakeAlerts.DISMISS_TEST, test.getAction());
            shadowOf(keyguard).setKeyguardLocked(true);
            new ScheduleReceiver().onReceive(app, test);
            assertNull(shadowOf(notices).getNotification(WakeAlerts.TEST_ID));
            assertTrue(prefs.armed());
            assertNull(MonitorService.active());
            assertNull(shadowOf(app).getNextStartedService());
            shadowOf(keyguard).setKeyguardLocked(false);
            tap(ac.get(), "定时监听恢复提醒");
            Intent channel = shadowOf(ac.get()).getNextStartedActivity();
            assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, channel.getAction());
            assertEquals(ScheduleReceiver.ID, channel.getStringExtra(Settings.EXTRA_CHANNEL_ID));
        }
    }

    @Test @Config(qualifiers = "en-rUS-w320dp-h610dp-normal-port-hdpi")
    public void englishStartupAndLockControlsStayLocal() {
        try (var ac = Robolectric.buildActivity(ScheduleActivity.class).setup()) {
            tap(ac.get(), "Start on opening TingYe");
            assertNotNull(find(ac.get(), Build.VERSION.SDK_INT < 30 ? "Start after reboot" : "Remind after reboot"));
            tap(ac.get(), "Auto-start and battery");
            Intent details = shadowOf(ac.get()).getNextStartedActivity();
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, details.getAction());
            assertEquals("package:" + app.getPackageName(), details.getDataString());
        }
        try (var ac = Robolectric.buildActivity(AlertSettingsActivity.class).setup()) {
            tap(ac.get(), "Test lock screen stop");
            Notification test = shadowOf(notices).getNotification(WakeAlerts.TEST_ID);
            assertEquals("Lock screen test · Tap to stop", test.extras.getString(Notification.EXTRA_TITLE));
            assertNull(shadowOf(app).getNextStartedService());
        }
    }

    @Test public void screenChangesDuringAnAlarmUpdateBothTargetsAndTheLockButtonWorks() {
        automatic();
        prefs.lockScreenAlarm(true);
        var sc = Robolectric.buildService(MonitorService.class).create();
        try {
            MonitorService service = sc.get();
            service.onStartCommand(new Intent(app, MonitorService.class).setAction(MonitorService.START), 0, 1);
            MonitorService.Session session = MonitorService.active();
            session.window = new ListeningWindow(daytime.end, daytime.start);
            session.mode = MonitorService.Mode.LISTENING;
            // Supply the same callback as the detector, without starting any audio capture.
            session.input = new Microphone(app, session.rule, true, service);
            service.triggered(session.input);
            assertSame(MonitorService.Mode.RINGING, session.mode);
            assertNull(session.input);
            assertTrue(shadowOf(shadowOf(notices).getNotification(18).contentIntent).isActivity());
            shadowOf(keyguard).setKeyguardLocked(true);
            app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
            shadowOf(Looper.getMainLooper()).idle();
            for (int id : new int[]{17, 18}) {
                Notification n = shadowOf(notices).getNotification(id);
                assertEquals(MonitorService.QUIET, shadowOf(n.contentIntent).getSavedIntent().getAction());
            }
            shadowOf(keyguard).setKeyguardLocked(false);
            app.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));
            shadowOf(Looper.getMainLooper()).idle();
            for (int id : new int[]{17, 18}) {
                Notification n = shadowOf(notices).getNotification(id);
                assertEquals(MainActivity.class.getName(), shadowOf(n.contentIntent)
                        .getSavedIntent().getComponent().getClassName());
            }
            shadowOf(keyguard).setKeyguardLocked(true);
            try (var alarm = Robolectric.buildActivity(AlarmActivity.class).setup()) {
                tap(alarm.get(), "我醒了");
                assertTrue(alarm.get().isFinishing());
                service.onStartCommand(expectCommand(MonitorService.QUIET), 0, 2);
                assertSame(MonitorService.Mode.REST, session.mode);
                assertTrue(keyguard.isKeyguardLocked());
                assertTrue(prefs.armed());
            }
            assertNull(shadowOf(notices).getNotification(18));
            assertNull(shadowOf(app).peekNextStartedActivity());
        } finally {
            sc.destroy();
        }
    }

    @Test public void enablingWhileAlreadyWaitingChangesTheControlsAndKeepsTheSession() {
        prefs.schedule(true, daytime);
        var sc = Robolectric.buildService(MonitorService.class).create();
        try {
            sc.get().onStartCommand(new Intent(app, MonitorService.class).setAction(MonitorService.START), 0, 1);
            MonitorService.Session waiting = MonitorService.active();
            assertSame(MonitorService.Mode.WAITING, waiting.mode);
            try (var editor = Robolectric.buildActivity(ScheduleActivity.class).setup()) {
                tap(editor.get(), "打开听夜时自动开启");
                tap(editor.get(), "保存设置");
                assertTrue(prefs.autoOpen());
                assertSame(waiting, MonitorService.active());
                assertEquals("暂停定时监听", shadowOf(notices).getNotification(17).actions[0].title);
            }
            try (var home = Robolectric.buildActivity(MainActivity.class).setup()) {
                assertNotNull(find(home.get(), "暂停定时监听"));
                assertNull(shadowOf(app).getNextStartedService());
                assertNull(waiting.input);
            }
            try (var editor = Robolectric.buildActivity(ScheduleActivity.class).setup()) {
                tap(editor.get(), "打开听夜时自动开启");
                tap(editor.get(), "保存设置");
                confirm(Dialog.BUTTON_POSITIVE);
                assertFalse(prefs.autoOpen());
                assertSame(waiting, MonitorService.active());
                assertTrue(prefs.armed());
                assertEquals("关闭定时监听", shadowOf(notices).getNotification(17).actions[0].title);
            }
        } finally {
            sc.destroy();
        }
    }

    @Test public void savingAutoStartFromAnOpenHomeStartsImmediatelyAndOnlyOnce() {
        prefs.schedule(true, daytime);
        try (var home = Robolectric.buildActivity(MainActivity.class).setup()) {
            tap(home.get(), "监听时段");
            Intent open = shadowOf(home.get()).getNextStartedActivity();
            assertNull(shadowOf(app).getNextStartedService());
            home.pause();
            try (var settings = Robolectric.buildActivity(ScheduleActivity.class, open).setup()) {
                home.stop();
                tap(settings.get(), "打开听夜时自动开启");
                tap(settings.get(), "保存设置");
                assertNull(shadowOf(app).getNextStartedService());
                home.restart().resume();
            }
            expectCommand(MonitorService.START);
            assertNotNull(find(home.get(), "正在启动…"));
            assertNotNull(find(home.get(), Labels.window(app, daytime)));
            assertFalse(home.get().scroll.findViewWithTag("start").isEnabled());
            home.windowFocusChanged(false).windowFocusChanged(true);
            assertNull(shadowOf(app).getNextStartedService());
        }
    }
}
