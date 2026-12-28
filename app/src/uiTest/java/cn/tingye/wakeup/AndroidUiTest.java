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
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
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
            assertEquals("22:00 至 次日 07:00", Labels.window(a, new Preferences(a).window()));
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
            assertEquals("23:37 至 次日 08:12", Labels.window(a, p.window()));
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
            assertEquals("晨光钢琴", t.selected().title(a));
            tap(a, "自然声音");
            tap(a, "山涧溪流");
            assertEquals("山涧溪流", t.selected().title(a));
            tap(a, "清亮旋律");
            tap(a, "晨间木琴");
            assertEquals("晨间木琴", t.selected().title(a));
            tap(a, "轻柔乐器");
            tap(a, "月光竖琴");
            assertEquals("月光竖琴", t.selected().title(a));
            tap(a, "进行曲");
            String[] marches = {"旭日号角", "春风列队", "山河晨行", "晨鼓轻骑"};
            for (String title : marches) {
                tap(a, title);
                assertEquals(title, t.selected().title(a));
            }
            assertEquals("cadence", t.selected().id);
            tap(a, "6 秒渐强");
            assertFalse(new Preferences(a).gradual());
            tap(a, "我的");
            assertNotNull(find(a, "还没有导入音乐"));
            tap(a, "导入音乐");
            Intent input = shadowOf(a).getNextStartedActivity();
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, input.getAction());
            assertEquals("audio/*", input.getType());
            assertTrue(input.hasCategory(Intent.CATEGORY_OPENABLE));
            assertTrue(input.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false));
            assertTrue((input.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
            assertNull(MonitorService.active());
        }
    }

    @Test
    public void aboutIsReachableFromHomeAndBothEndsOfTheGuide() {
        try (var ac = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity home = ac.get();
            tap(home, "关于听夜");
            assertEquals(AboutActivity.class.getName(),
                    shadowOf(home).getNextStartedActivity().getComponent().getClassName());
        }
        try (var ac = Robolectric.buildActivity(GuideActivity.class).setup()) {
            GuideActivity guide = ac.get();
            for (String button : List.of("关于", "关于听夜")) {
                tap(guide, button);
                assertEquals(AboutActivity.class.getName(),
                        shadowOf(guide).getNextStartedActivity().getComponent().getClassName());
            }
        }
        assertNull(MonitorService.active());
    }

    @Test
    public void aboutShowsSameAddressItCopiesAndOpensOnlyOnRequest() {
        String address = "https://github.com/AlexWangDa/TingYe";
        Application app = RuntimeEnvironment.getApplication();
        ClipboardManager clipboard = app.getSystemService(ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText("test", "unchanged"));
        try (var ac = Robolectric.buildActivity(AboutActivity.class).setup()) {
            AboutActivity a = ac.get();
            assertNotNull(find(a, "纯本地运行 · 无广告 · 免费使用"));
            assertTrue(((TextView) find(a, address)).isTextSelectable());
            assertNotNull(find(a, "听夜 " + BuildConfig.VERSION_NAME));
            assertNull(shadowOf(a).peekNextStartedActivity());
            assertNull(shadowOf(a).getLastRequestedPermission());
            assertEquals("unchanged", clipboard.getPrimaryClip().getItemAt(0).getText());
            tap(a, "复制地址");
            assertEquals(1, clipboard.getPrimaryClip().getItemCount());
            assertEquals(address, clipboard.getPrimaryClip().getItemAt(0).getText());
            assertNull(shadowOf(a).peekNextStartedActivity());
            tap(a, "打开仓库");
            Intent open = shadowOf(a).getNextStartedActivity();
            assertEquals(Intent.ACTION_VIEW, open.getAction());
            assertEquals(address, open.getDataString());
            assertNull(open.getExtras());
            assertNull(open.getClipData());
            assertNull(MonitorService.active());
        }
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h610dp-normal-port-hdpi")
    public void aboutKeepsLinkAndLicensesUsableWithoutBrowser() {
        Application app = RuntimeEnvironment.getApplication();
        shadowOf(app).checkActivities(true);
        try (var ac = Robolectric.buildActivity(AboutActivity.class).setup()) {
            AboutActivity a = ac.get();
            assertNotNull(find(a, "Fully offline · No ads · Free to use"));
            tap(a, "Open repository");
            assertEquals(a.getString(R.string.no_browser),
                    org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
            tap(a, "Copy link");
            assertEquals("https://github.com/AlexWangDa/TingYe",
                    a.getSystemService(ClipboardManager.class).getPrimaryClip().getItemAt(0).getText());
            tap(a, a.getString(R.string.font_license));
            TextView license = ShadowDialog.getLatestDialog().findViewById(android.R.id.message);
            assertTrue(license.getText().toString().contains("SIL OPEN FONT LICENSE"));
            ShadowDialog.getLatestDialog().dismiss();
            assertNull(MonitorService.active());
        } finally {
            shadowOf(app).checkActivities(false);
        }
    }

    @Test
    public void homeChecksPermissionsAgainOnReturnWithoutStartingAnything() {
        Application app = RuntimeEnvironment.getApplication();
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS);
        shadowOf(manager).setNotificationsEnabled(false);
        try (var ac = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = ac.get();
            assertNotNull(find(a, "麦克风和通知未开启"));
            assertNull(shadowOf(a).getLastRequestedPermission());
            assertNull(shadowOf(a).peekNextStartedActivity());
            tap(a, "去设置");
            assertEquals(AlertSettingsActivity.class.getName(),
                    shadowOf(a).getNextStartedActivity().getComponent().getClassName());
            ac.pause();
            shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
            ac.resume();
            assertNotNull(find(a, "通知已关闭"));
            ac.pause();
            shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
            shadowOf(manager).setNotificationsEnabled(true);
            ac.resume();
            assertNull(a.scroll.findViewWithTag("permission-prompt"));
            assertNotNull(find(a, "权限与通知"));
            ac.pause();
            shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO);
            ac.resume();
            assertNotNull(find(a, "请允许使用麦克风"));
            assertNull(MonitorService.active());
        }
    }

    @Test
    public void micSetupAsksOnlyAfterTapAndLinksToSettingsAfterDenial() {
        Application app = RuntimeEnvironment.getApplication();
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO);
        try (var ac = Robolectric.buildActivity(AlertSettingsActivity.class).setup()) {
            AlertSettingsActivity a = ac.get();
            assertNull(shadowOf(a).getLastRequestedPermission());
            tap(a, "麦克风");
            var ask = shadowOf(a).getLastRequestedPermission();
            assertEquals(List.of(Manifest.permission.RECORD_AUDIO), List.of(ask.requestedPermissions));
            a.onRequestPermissionsResult(ask.requestCode, ask.requestedPermissions, new int[]{-1});
            tap(a, "麦克风");
            Intent settings = shadowOf(a).getNextStartedActivity();
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, settings.getAction());
            assertEquals("package:" + a.getPackageName(), settings.getDataString());
            ac.pause();
            shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
            ac.resume();
            assertTrue(new WakeAlerts.Access(a).microphone);
            assertNull(MonitorService.active());
            assertFalse(new Preferences(a).armed());
        }
    }

    @Test
    public void notificationPermissionAndBothChannelSettingsUseTheRightApp() {
        Application app = RuntimeEnvironment.getApplication();
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS);
        shadowOf(manager).setNotificationsEnabled(false);
        try (var ac = Robolectric.buildActivity(AlertSettingsActivity.class).setup()) {
            AlertSettingsActivity a = ac.get();
            tap(a, "应用通知");
            if (Build.VERSION.SDK_INT >= 33) {
                var ask = shadowOf(a).getLastRequestedPermission();
                assertEquals(List.of(Manifest.permission.POST_NOTIFICATIONS), List.of(ask.requestedPermissions));
                a.onRequestPermissionsResult(ask.requestCode, ask.requestedPermissions, new int[]{-1});
                tap(a, "应用通知");
            }
            Intent settings = shadowOf(a).getNextStartedActivity();
            assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, settings.getAction());
            assertEquals(a.getPackageName(), settings.getStringExtra(Settings.EXTRA_APP_PACKAGE));
            assertFalse(WakeAlerts.test(a));
            ac.pause();
            shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
            shadowOf(manager).setNotificationsEnabled(true);
            ac.resume();
            for (String id : List.of(WakeAlerts.ALARM, WakeAlerts.LISTEN)) {
                tap(a, id.equals(WakeAlerts.ALARM) ? "唤醒提醒" : "监听状态");
                Intent channel = shadowOf(a).getNextStartedActivity();
                assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, channel.getAction());
                assertEquals(a.getPackageName(), channel.getStringExtra(Settings.EXTRA_APP_PACKAGE));
                assertEquals(id, channel.getStringExtra(Settings.EXTRA_CHANNEL_ID));
            }
            assertNull(MonitorService.active());
        }
    }

    @Test
    public void lowImportanceAlarmIsReportedInsteadOfBeingSilentlyReplaced() {
        Application app = RuntimeEnvironment.getApplication();
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS);
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(WakeAlerts.ALARM, "alarm",
                NotificationManager.IMPORTANCE_LOW));
        new Preferences(app).lockScreenAlarm(true);
        try (var ac = Robolectric.buildActivity(MainActivity.class).setup()) {
            assertNotNull(find(ac.get(), "唤醒提醒可能不弹出"));
            assertEquals(NotificationManager.IMPORTANCE_LOW,
                    manager.getNotificationChannel(WakeAlerts.ALARM).getImportance());
            assertNull(WakeAlerts.alarm(app, false, 0).fullScreenIntent);
        }
    }

    @Test
    public void notificationPreviewReturnsHomeWithoutChangingSessionOrSchedule() {
        Application app = RuntimeEnvironment.getApplication();
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        Preferences prefs = new Preferences(app);
        prefs.setArmed(true);
        prefs.lockScreenAlarm(true);
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        try (var ac = Robolectric.buildActivity(AlertSettingsActivity.class).setup()) {
            AlertSettingsActivity a = ac.get();
            tap(a, "发送测试通知");
            Notification n = shadowOf(manager).getNotification(WakeAlerts.TEST_ID);
            assertNotNull(n);
            assertEquals(WakeAlerts.ALARM, n.getChannelId());
            assertEquals(20000L, n.getTimeoutAfter());
            assertNull(n.fullScreenIntent);
            assertTrue((n.flags & Notification.FLAG_AUTO_CANCEL) != 0);
            assertEquals(MainActivity.class.getName(),
                    shadowOf(n.contentIntent).getSavedIntent().getComponent().getClassName());
            assertEquals(1, n.actions.length);
            Intent dismiss = shadowOf(n.actions[0].actionIntent).getSavedIntent();
            assertEquals(WakeAlerts.DISMISS_TEST, dismiss.getAction());
            new ScheduleReceiver().onReceive(app, dismiss);
            assertNull(shadowOf(manager).getNotification(WakeAlerts.TEST_ID));
            assertTrue(prefs.armed());
            assertNull(MonitorService.active());
        }
    }

    @Test
    public void alarmBodyGoesHomeAndActionsSilenceOrStopWithoutATrampoline() {
        Application app = RuntimeEnvironment.getApplication();
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        WakeAlerts.prepare(app);
        assertEquals(NotificationManager.IMPORTANCE_HIGH, app.getSystemService(NotificationManager.class)
                .getNotificationChannel(WakeAlerts.ALARM).getImportance());
        assertFalse(new Preferences(app).lockScreenAlarm());
        Notification n = WakeAlerts.alarm(app, true, 0);
        assertNull(n.fullScreenIntent);
        assertEquals(Notification.CATEGORY_ALARM, n.category);
        assertEquals(Notification.VISIBILITY_PUBLIC, n.visibility);
        assertTrue((n.flags & Notification.FLAG_ONGOING_EVENT) != 0);
        Intent home = shadowOf(n.contentIntent).getSavedIntent();
        assertEquals(MainActivity.class.getName(), home.getComponent().getClassName());
        assertTrue((home.getFlags() & Intent.FLAG_ACTIVITY_CLEAR_TOP) != 0);
        assertEquals(3, n.actions.length);
        assertEquals("我醒了", n.actions[0].title);
        assertTrue(shadowOf(n.actions[0].actionIntent).isService());
        Intent quiet = shadowOf(n.actions[0].actionIntent).getSavedIntent();
        assertEquals(MonitorService.class.getName(), quiet.getComponent().getClassName());
        assertEquals(MonitorService.QUIET, quiet.getAction());
        assertEquals(n.contentIntent, n.actions[1].actionIntent);
        assertEquals("关闭定时监听", n.actions[2].title);
        assertEquals(MonitorService.STOP, shadowOf(n.actions[2].actionIntent).getSavedIntent().getAction());
        assertEquals("结束监听", WakeAlerts.alarm(app, false, R.string.silent_notice).actions[2].title);
        assertNull(MonitorService.active());
    }

    @Test
    public void lockControlRequiresExplicitOptInAndSupportsPermissionFallback() {
        Application app = RuntimeEnvironment.getApplication();
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        try (var ac = Robolectric.buildActivity(AlertSettingsActivity.class).setup()) {
            AlertSettingsActivity a = ac.get();
            assertNull(shadowOf(a).peekNextStartedActivity());
            tap(a, "锁屏时显示停铃页");
            assertTrue(new Preferences(a).lockScreenAlarm());
            Notification n = WakeAlerts.alarm(a, true, 0);
            if (Build.VERSION.SDK_INT >= 34 && !new WakeAlerts.Access(a).fullScreen) {
                Intent i = shadowOf(a).getNextStartedActivity();
                assertEquals(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, i.getAction());
                assertEquals("package:" + a.getPackageName(), i.getDataString());
                assertNull(n.fullScreenIntent);
            } else {
                assertNotNull(n.fullScreenIntent);
                assertEquals(AlarmActivity.class.getName(),
                        shadowOf(n.fullScreenIntent).getSavedIntent().getComponent().getClassName());
            }
            tap(a, "锁屏时显示停铃页");
            assertNull(WakeAlerts.alarm(a, true, 0).fullScreenIntent);
            assertNull(MonitorService.active());
        }
        try (var ac = Robolectric.buildActivity(AlarmActivity.class).setup()) {
            assertTrue(ac.get().isFinishing());
        }
    }

    @Test
    public void multiSelectPreservesOrderAndSkipsDuplicatesAndNonUriItems() {
        Uri a = Uri.parse("content://documents/one");
        Uri b = Uri.parse("content://documents/two");
        ClipData items = ClipData.newRawUri("one", a);
        items.addItem(new ClipData.Item(b));
        items.addItem(new ClipData.Item(a));
        items.addItem(new ClipData.Item("no uri"));
        Intent data = new Intent().setData(b);
        assertEquals(List.of(b), MusicActivity.documents(data));
        data.setClipData(items);
        assertEquals(List.of(a, b), MusicActivity.documents(data));
        assertTrue(MusicActivity.documents(new Intent()).isEmpty());
        Application app = RuntimeEnvironment.getApplication();
        TrackLibrary library = new TrackLibrary(app);
        String previous = library.selected().id;
        var result = library.importDocuments(List.of(Uri.parse("file:///invalid"), Uri.EMPTY));
        assertEquals(0, result.count);
        assertEquals(2, result.skipped);
        assertEquals(app.getString(R.string.use_picker), result.message(app));
        assertEquals(previous, library.selected().id);
    }

    @Test
    public void rulesSavedAndRestoreDefaults() {
        try (var ac = Robolectric.buildActivity(RulesActivity.class).setup()) {
            RulesActivity a = ac.get();
            Preferences p = new Preferences(a);
            assertEquals("10 秒内 3 次", Labels.rule(a, p.rule()));
            tap(a, "增加触发次数");
            tap(a, "增加时间范围");
            assertEquals("15 秒内 4 次", Labels.rule(a, p.rule()));
            tap(a, "减少时间范围");
            tap(a, "减少时间范围");
            assertEquals(5, p.rule().seconds);
            assertFalse(find(a, "减少时间范围").isEnabled());
            tap(a, "恢复默认");
            assertEquals("10 秒内 3 次", Labels.rule(a, p.rule()));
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
            assertTrue(svc.getString(MonitorService.takeFailure()).contains("麦克风"));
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
            assertEquals(0, MonitorService.takeFailure());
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

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h760dp-normal-port-xxhdpi")
    public void englishHomeAndLanguageChooser() {
        try (var ac = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = ac.get();
            assertEquals("TingYe", a.getString(R.string.app_name));
            assertNotNull(find(a, "Enable schedule"));
            assertNotNull(find(a, "Sound test"));
            assertNotNull(find(a, "Sleep well"));
            assertEquals("22:00 to 07:00 next day", Labels.window(a, new Preferences(a).window()));
            assertEquals("3 in 10 s", Labels.rule(a, Rule.DEFAULT));
            assertEquals("9 h", Labels.duration(a, new Preferences(a).window()));
            assertEquals("1 h 5 min", Labels.duration(a, new ListeningWindow(0, 65)));
            assertEquals("3 min", Labels.duration(a, new ListeningWindow(12, 15)));
            assertEquals(0, AppLanguage.selection(a));
            tap(a, "Language");
            android.app.AlertDialog dialog = (android.app.AlertDialog) ShadowDialog.getLatestDialog();
            assertTrue(dialog.isShowing());
            android.widget.ListView choices = dialog.getListView();
            assertEquals(3, choices.getCount());
            assertEquals("System default", choices.getItemAtPosition(0));
            assertEquals("简体中文", choices.getItemAtPosition(1));
            assertEquals("English", choices.getItemAtPosition(2));
            assertEquals(0, choices.getCheckedItemPosition());
            dialog.dismiss();
            assertNull(MonitorService.active());
        }
    }

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h760dp-normal-port-xxhdpi")
    public void englishEditorsGuideAndLicense() {
        try (var ac = Robolectric.buildActivity(ScheduleActivity.class).setup()) {
            ScheduleActivity a = ac.get();
            assertNotNull(find(a, "End, 07:00 next day"));
            assertNotNull(find(a, "Use daily schedule"));
            assertNotNull(find(a, "Save settings"));
        }
        try (var ac = Robolectric.buildActivity(RulesActivity.class).setup()) {
            RulesActivity a = ac.get();
            tap(a, "Increase Loud sounds");
            assertEquals("4 in 10 s", Labels.rule(a, new Preferences(a).rule()));
            tap(a, "Reset");
            assertEquals("3 in 10 s", Labels.rule(a, new Preferences(a).rule()));
            assertNotNull(find(a, "Start test"));
        }
        try (var ac = Robolectric.buildActivity(GuideActivity.class).setup()) {
            GuideActivity a = ac.get();
            assertNotNull(find(a, "Sleep and safety"));
            tap(a, "About");
            assertEquals(AboutActivity.class.getName(),
                    shadowOf(a).getNextStartedActivity().getComponent().getClassName());
        }
        try (var ac = Robolectric.buildActivity(AboutActivity.class).setup()) {
            AboutActivity a = ac.get();
            assertNotNull(find(a, "About TingYe"));
            assertNotNull(find(a, "© 2026 AlexWangDa"));
            tap(a, "Open source licenses");
            android.app.AlertDialog dialog = (android.app.AlertDialog) ShadowDialog.getLatestDialog();
            TextView notice = dialog.findViewById(android.R.id.message);
            assertTrue(notice.getText().toString().contains("Copyright (c) 2026 AlexWangDa"));
            dialog.dismiss();
        }
        try (var ac = Robolectric.buildActivity(HistoryActivity.class).setup()) {
            HistoryActivity a = ac.get();
            assertNotNull(find(a, "No sessions yet"));
            tap(a, "Keep last 7 sessions");
            assertNotNull(find(a, "History is off"));
        }
    }

    @Test
    @Config(qualifiers = "en-rGB-w320dp-h610dp-normal-port-hdpi")
    public void trackNamesLocalizeWithoutChangingTheSelectionOrImportedTitle() {
        try (var ac = Robolectric.buildActivity(MusicActivity.class).setup()) {
            MusicActivity a = ac.get();
            TrackLibrary library = new TrackLibrary(a);
            assertEquals("Daybreak Piano", library.selected().title(a));
            tap(a, "Nature");
            tap(a, "Mountain Stream");
            assertEquals("stream", library.selected().id);
            android.content.res.Configuration cfg = new android.content.res.Configuration();
            cfg.setLocale(java.util.Locale.SIMPLIFIED_CHINESE);
            android.content.Context zh = a.createConfigurationContext(cfg);
            assertEquals("山涧溪流", library.selected().title(zh));
            assertEquals("Mountain Stream", library.selected().title(a));
            TrackLibrary.Track local = new TrackLibrary.Track("id", "海边 / Sunrise", new java.io.File("test"));
            assertEquals(local.title(zh), local.title(a));
            assertEquals("海边 / Sunrise", local.title(a));
            tap(a, "Mine");
            assertNotNull(find(a, "No imported sounds"));
            tap(a, "Import");
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, shadowOf(a).getNextStartedActivity().getAction());
        }
    }

    @Test
    public void languageSwitchPersistsWithoutChangingAlarmSettings() {
        try (var ac = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = ac.get();
            new Preferences(a).schedule(true, new ListeningWindow(1203, 388));
            new TrackLibrary(a).select(TrackLibrary.DAWN);
            AppLanguage.apply(a, 2);
            shadowOf(android.os.Looper.getMainLooper()).idle();
            Application app = RuntimeEnvironment.getApplication();
            assertEquals(2, AppLanguage.selection(app));
            if (Build.VERSION.SDK_INT < 33) {
                assertEquals("TingYe", AppLanguage.localized(app).getString(R.string.app_name));
                assertNotNull(find(ac.get(), "Enable schedule"));
            } else {
                assertEquals("en", app.getSystemService(android.app.LocaleManager.class)
                        .getApplicationLocales().toLanguageTags());
            }
            assertEquals("dawn", new TrackLibrary(app).selected().id);
            assertEquals("20:03 – 06:28", new Preferences(app).window().shortLabel());
            assertNull(MonitorService.active());
        }
        try (var ac = Robolectric.buildActivity(MainActivity.class).setup()) {
            assertEquals(2, AppLanguage.selection(ac.get()));
            AppLanguage.apply(ac.get(), 1);
            shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals(1, AppLanguage.selection(RuntimeEnvironment.getApplication()));
            if (Build.VERSION.SDK_INT < 33) {
                assertNotNull(find(ac.get(), "开启定时监听"));
            }
        }
        try (var ac = Robolectric.buildActivity(MainActivity.class).setup()) {
            AppLanguage.apply(ac.get(), 0);
            shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals(0, AppLanguage.selection(RuntimeEnvironment.getApplication()));
            assertNull(MonitorService.active());
        }
    }

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h760dp-normal-port-xxhdpi")
    public void englishStandbyNotificationAndRecoveryDoNotStartRecording() {
        Application app = RuntimeEnvironment.getApplication();
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS);
        Preferences prefs = new Preferences(app);
        int now = LocalTime.now().toSecondOfDay() / 60;
        prefs.schedule(true, new ListeningWindow((now + 90) % 1440, (now + 150) % 1440));
        prefs.setArmed(true);
        new ScheduleReceiver().onReceive(app, new Intent(Intent.ACTION_BOOT_COMPLETED));
        NotificationManager notices = app.getSystemService(NotificationManager.class);
        Notification reminder = shadowOf(notices).getAllNotifications().get(0);
        assertEquals("Resume your schedule", reminder.extras.getString(Notification.EXTRA_TITLE));
        assertNull(MonitorService.active());
        var sc = Robolectric.buildService(MonitorService.class).create();
        try {
            MonitorService svc = sc.get();
            svc.onStartCommand(new Intent(svc, MonitorService.class)
                    .setAction(MonitorService.START), 0, 1);
            MonitorService.Session session = MonitorService.active();
            assertNotNull(session);
            assertNull(session.input);
            MonitorService.languageChanged();
            assertSame(session, MonitorService.active());
            assertEquals(1, shadowOf(notices).getAllNotifications().size());
            Notification standby = shadowOf(notices).getAllNotifications().get(0);
            assertEquals("On standby · Mic off", standby.extras.getString(Notification.EXTRA_TITLE));
            assertEquals("Disable schedule", standby.actions[0].title);
            if (Build.VERSION.SDK_INT < 33) {
                try (var ac = Robolectric.buildActivity(MainActivity.class).setup()) {
                    AppLanguage.apply(ac.get(), 1);
                    shadowOf(android.os.Looper.getMainLooper()).idle();
                    assertSame(session, MonitorService.active());
                    assertNotNull(find(ac.get(), "定时待机"));
                    Notification switched = shadowOf(notices).getAllNotifications().get(0);
                    assertEquals("定时待机 · 麦克风已关闭", switched.extras.getString(Notification.EXTRA_TITLE));
                    assertEquals("关闭定时监听", switched.actions[0].title);
                }
            }
            assertNull(session.input);
            svc.onStartCommand(new Intent(svc, MonitorService.class)
                    .setAction(MonitorService.STOP), 0, 2);
            assertNull(MonitorService.active());
        } finally {
            sc.destroy();
        }
    }
}
