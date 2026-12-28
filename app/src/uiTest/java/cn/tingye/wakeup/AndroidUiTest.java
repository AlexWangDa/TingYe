package cn.tingye.wakeup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.Application;
import android.app.Dialog;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Optional Android framework checks. Run with -PuiSdk=35, for example. No real audio device is used
 * here. ServiceWindowTest covers the emulator microphone.
 */
@RunWith(RobolectricTestRunner.class)
@Config(
        sdk = {26, 31, 33, 34, 35, 36},
        qualifiers = "zh-rCN-w360dp-h760dp-normal-port-xxhdpi")
public class AndroidUiTest {
    private static void visit(View v, List<View> target) {
        target.add(v);
        if (v instanceof ViewGroup g) {
            for (int i = 0; i < g.getChildCount(); i++) visit(g.getChildAt(i), target);
        }
    }

    private static List<View> all(Activity a) {
        List<View> vs = new ArrayList<>();
        visit(a.getWindow().getDecorView(), vs);
        return vs;
    }

    private static View find(Activity a, String label) {
        for (View v : all(a)) {
            if (v instanceof TextView t && label.contentEquals(t.getText())) return v;
            if (v.getContentDescription() != null
                    && v.getContentDescription().toString().startsWith(label)) return v;
        }
        fail("Missing " + label + " on " + a);
        return null;
    }

    private static void tap(Activity a, String key) {
        View v = find(a, key);
        while (!v.isClickable() && v.getParent() instanceof View parent) v = parent;
        assertTrue(v.isEnabled());
        if (v instanceof CompoundButton b) {
            boolean before = b.isChecked();
            v.performClick();
            assertNotEquals(key, before, b.isChecked());
        } else assertTrue(key, v.performClick());
    }

    @Test
    public void homeLaunchesWithoutRecorder() {
        try (var ac = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = ac.get();
            assertNull(MonitorService.active());
            assertEquals("听夜", a.getString(R.string.app_name));
            assertNotNull(a.getWindow().getDecorView().findViewWithTag("start"));
            assertEquals("22:00 至 次日 07:00", new Preferences(a).window().fullLabel());
            assertNotNull(find(a, "开启定时监听"));
            assertNotNull(find(a, "声音测试"));
            tap(a, "监听时段");
            assertEquals(
                    ScheduleActivity.class.getName(),
                    shadowOf(a).getNextStartedActivity().getComponent().getClassName());
            assertNull(MonitorService.active());
        }
    }

    @Test
    public void schedulePersistsAndSwitchesToManual() {
        try (var ac = Robolectric.buildActivity(ScheduleActivity.class).setup()) {
            ScheduleActivity a = ac.get();
            Preferences p = new Preferences(a);
            assertTrue(p.timed());
            assertNotNull(find(a, "22:00"));
            assertNotNull(find(a, "结束时间，次日 07:00"));
            tap(a, "每天按时段监听");
            tap(a, "保存设置");
            assertFalse(p.timed());
            assertFalse(p.armed());
            assertNull(MonitorService.active());
        }
        try (var ac = Robolectric.buildActivity(MainActivity.class).setup()) {
            assertNotNull(find(ac.get(), "开始监听"));
            assertNull(MonitorService.active());
        }
    }

    @Test
    public void chooseTimesAndRejectIdenticalEndpoints() {
        try (var ac = Robolectric.buildActivity(ScheduleActivity.class).setup()) {
            ScheduleActivity a = ac.get();
            Preferences p = new Preferences(a);
            tap(a, "开始时间");
            TimePickerDialog dialog = (TimePickerDialog) ShadowDialog.getLatestDialog();
            dialog.updateTime(7, 0);
            dialog.getButton(Dialog.BUTTON_POSITIVE).performClick();
            android.os.Looper main = android.os.Looper.getMainLooper();
            shadowOf(main).idle();
            assertFalse(find(a, "保存设置").isEnabled());
            tap(a, "开始时间");
            dialog = (TimePickerDialog) ShadowDialog.getLatestDialog();
            dialog.updateTime(23, 37);
            dialog.getButton(Dialog.BUTTON_POSITIVE).performClick();
            shadowOf(main).idle();
            assertTrue(find(a, "保存设置").isEnabled());
            tap(a, "结束时间");
            dialog = (TimePickerDialog) ShadowDialog.getLatestDialog();
            dialog.updateTime(8, 12);
            dialog.getButton(Dialog.BUTTON_POSITIVE).performClick();
            shadowOf(main).idle();
            tap(a, "保存设置");
            assertEquals("23:37 至 次日 08:12", p.window().fullLabel());
            assertFalse(p.armed());
        }
    }

    @Test
    public void requestExactAlarmOnlyInExplicitSettings() {
        try (var ac = Robolectric.buildActivity(ScheduleActivity.class).setup()) {
            ScheduleActivity a = ac.get();
            assertNull(shadowOf(a).peekNextStartedActivity());
            if (Build.VERSION.SDK_INT >= 31) {
                tap(a, "准时启动");
                Intent i = shadowOf(a).getNextStartedActivity();
                assertEquals(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, i.getAction());
                assertEquals("package:" + a.getPackageName(), i.getDataString());
            } else {
                assertTrue(ScheduleReceiver.precise(a));
            }
            assertNull(MonitorService.active());
        }
    }

    @Test
    public void interruptedScheduleNeverOpensMicrophoneOnItsOwn() {
        Preferences p = new Preferences(RuntimeEnvironment.getApplication());
        p.setArmed(true);
        try (var ac = Robolectric.buildActivity(MainActivity.class).setup()) {
            assertNull(MonitorService.active());
            MainActivity a = ac.get();
            assertNotNull(find(a, "恢复定时监听"));
            tap(a, "取消定时计划");
            assertFalse(p.armed());
            assertNotNull(find(a, "开启定时监听"));
            assertNull(MonitorService.active());
        }
    }

    @Test
    public void chooseSeveralTypesAndRequestPrivateMusic() {
        try (var ac = Robolectric.buildActivity(MusicActivity.class).setup()) {
            MusicActivity a = ac.get();
            TrackLibrary t = new TrackLibrary(a);
            assertEquals("晨光钢琴", t.selected().title);
            tap(a, "自然声音");
            tap(a, "山涧溪流");
            assertEquals("山涧溪流", t.selected().title);
            tap(a, "清亮旋律");
            tap(a, "晨间木琴");
            assertEquals("晨间木琴", t.selected().title);
            tap(a, "轻柔乐器");
            tap(a, "月光竖琴");
            assertEquals("月光竖琴", t.selected().title);
            tap(a, "6 秒渐强");
            assertFalse(new Preferences(a).gradual());
            tap(a, "我的");
            assertNotNull(find(a, "还没有导入音乐"));
            tap(a, "导入音乐");
            Intent input = shadowOf(a).getNextStartedActivity();
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, input.getAction());
            assertEquals("audio/*", input.getType());
            assertTrue(input.hasCategory(Intent.CATEGORY_OPENABLE));
            assertTrue((input.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
            assertNull(MonitorService.active());
        }
    }

    @Test
    public void rulesSavedAndRestoreDefaults() {
        try (var ac = Robolectric.buildActivity(RulesActivity.class).setup()) {
            RulesActivity a = ac.get();
            Preferences p = new Preferences(a);
            assertEquals("10 秒内 3 次", p.rule().summary());
            tap(a, "增加触发次数");
            tap(a, "增加时间范围");
            assertEquals("15 秒内 4 次", p.rule().summary());
            tap(a, "减少时间范围");
            tap(a, "减少时间范围");
            assertEquals(5, p.rule().seconds);
            assertFalse(find(a, "减少时间范围").isEnabled());
            tap(a, "恢复默认");
            assertEquals("10 秒内 3 次", p.rule().summary());
            assertNull(MonitorService.active());
        }
    }

    @Test
    public void optOutOfHistoryAndReadGuide() {
        try (var ac = Robolectric.buildActivity(HistoryActivity.class).setup()) {
            HistoryActivity a = ac.get();
            assertNotNull(find(a, "暂无监听记录"));
            tap(a, "保留最近 7 次记录");
            assertFalse(new NightHistory(a).enabled());
            assertNotNull(find(a, "已关闭记录"));
        }
        try (var ac = Robolectric.buildActivity(GuideActivity.class).setup()) {
            GuideActivity a = ac.get();
            assertNotNull(find(a, "本机隐私"));
            tap(a, "通知设置");
            Intent i = shadowOf(a).getNextStartedActivity();
            assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, i.getAction());
            assertEquals(a.getPackageName(), i.getStringExtra(Settings.EXTRA_APP_PACKAGE));
            assertNull(MonitorService.active());
        }
    }

    @Test
    public void standbyRequiresPermissionAndStaysPrivate() {
        Application app = RuntimeEnvironment.getApplication();
        Preferences p = new Preferences(app);
        int minute = LocalTime.now().toSecondOfDay() / 60;
        p.schedule(true, new ListeningWindow((minute + 60) % 1440, (minute + 180) % 1440));
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO);
        var denied = Robolectric.buildService(MonitorService.class).create();
        try {
            MonitorService svc = denied.get();
            svc.onStartCommand(
                    new Intent(svc, MonitorService.class).setAction(MonitorService.START), 0, 1);
            assertNull(MonitorService.active());
            assertFalse(p.armed());
            assertTrue(MonitorService.takeFailure().contains("麦克风"));
        } finally {
            denied.destroy();
        }
        shadowOf(app)
                .grantPermissions(
                        Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS);
        var sc = Robolectric.buildService(MonitorService.class).create();
        try {
            MonitorService svc = sc.get();
            svc.onStartCommand(
                    new Intent(svc, MonitorService.class).setAction(MonitorService.START), 0, 2);
            assertNull(MonitorService.takeFailure());
            assertNotNull(MonitorService.active());
            assertTrue(p.armed());
            assertSame(MonitorService.Mode.WAITING, MonitorService.active().mode);
            assertNull(MonitorService.active().input);
            assertFalse(shadowOf(svc).isForegroundStopped());
            if (Build.VERSION.SDK_INT >= 30) {
                int bits = svc.getForegroundServiceType();
                assertEquals(
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                                | ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                        bits);
            }
            svc.onStartCommand(
                    new Intent(svc, MonitorService.class).setAction(MonitorService.STOP), 0, 3);
            assertFalse(p.armed());
            assertNull(MonitorService.active());
        } finally {
            sc.destroy();
        }
    }

    @Test
    public void interruptedScheduleCanOnlyRemind() {
        Application app = RuntimeEnvironment.getApplication();
        shadowOf(app)
                .grantPermissions(
                        Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS);
        Preferences p = new Preferences(app);
        p.setArmed(true);
        ScheduleReceiver receiver = new ScheduleReceiver();
        receiver.onReceive(app, new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertNull(MonitorService.active());
        assertNull(shadowOf(app).getNextStartedService());
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        assertEquals(1, shadowOf(nm).getAllNotifications().size());
        Notification n = shadowOf(nm).getAllNotifications().get(0);
        assertTrue(n.extras.getCharSequence(Notification.EXTRA_TITLE).toString().contains("恢复"));
        assertNotNull(n.contentIntent);
        ScheduleReceiver.disarm(app);
        assertTrue(shadowOf(nm).getAllNotifications().isEmpty());
        assertFalse(p.armed());
        receiver.onReceive(app, new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertTrue(shadowOf(nm).getAllNotifications().isEmpty());
        assertNull(shadowOf(app).getNextStartedService());
    }

    @Test
    public void alarmsRescheduleOrCancelWithoutOpeningMicrophone() {
        Application app = RuntimeEnvironment.getApplication();
        AlarmManager clocks = app.getSystemService(AlarmManager.class);
        var fake = shadowOf(clocks);
        if (Build.VERSION.SDK_INT >= 31) {
            org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(false);
            assertFalse(ScheduleReceiver.precise(app));
        }
        long now = System.currentTimeMillis();
        ScheduleReceiver.schedule(app, now + 120000);
        assertEquals(1, fake.getScheduledAlarms().size());
        var a = fake.peekNextScheduledAlarm();
        assertEquals(AlarmManager.RTC_WAKEUP, a.getType());
        assertTrue(a.isAllowWhileIdle());
        assertEquals(now + 120000, a.getTriggerAtMs());
        if (Build.VERSION.SDK_INT >= 31) {
            org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true);
            assertTrue(ScheduleReceiver.precise(app));
        }
        ScheduleReceiver.schedule(app, now + 300000);
        assertEquals(1, fake.getScheduledAlarms().size());
        assertEquals(now + 300000, fake.peekNextScheduledAlarm().getTriggerAtMs());
        ScheduleReceiver.disarm(app);
        assertTrue(fake.getScheduledAlarms().isEmpty());
        assertNull(MonitorService.active());
    }
}
