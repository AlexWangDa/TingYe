package cn.tingye.wakeup;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/** Permission checks and a harmless notification preview. No listening action is queued here. */
public final class AlertSettingsActivity extends NightActivity {
    private static final int REQUEST_ACCESS = 52;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        page(getString(R.string.access_title));
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code == REQUEST_ACCESS) refresh();
    }

    private void refresh() {
        WakeAlerts.prepare(this);
        WakeAlerts.Access access = new WakeAlerts.Access(this);
        MonitorService.refreshControls();
        body.removeAllViews();
        body.addView(heading(getString(R.string.access_heading)));
        space(body, 10);
        LinearLayout permissions = card();
        boolean askedMic = preferences.store.getBoolean("askedMic", false);
        boolean askNotice = canRequestNotifications();
        int microphone = access.muted ? R.string.mic_muted_label : access.microphone
                ? R.string.allowed : askedMic ? R.string.access_settings : R.string.allow;
        permissions.addView(row(R.drawable.ic_mic, getString(R.string.access_mic), getString(microphone),
                v -> microphoneSettings(access, askedMic)), line());
        divider(permissions, 52);
        int notification = access.notifications ? R.string.allowed : askNotice
                ? R.string.allow : R.string.access_settings;
        permissions.addView(row(R.drawable.ic_notice, getString(R.string.access_notifications),
                getString(notification), v -> notificationSettings()), line());
        body.addView(permissions, line());
        if (!access.microphone || access.muted) {
            hint(access.muted ? R.string.access_muted_hint : R.string.access_microphone_hint, true);
        }
        if (!access.notifications) hint(R.string.access_notice_hint, true);
        if (access.microphone && !access.muted && access.notifications) {
            hint(preferences.autoOpen() ? R.string.access_auto_ready : R.string.access_ready, false);
        }

        space(body, 22);
        body.addView(heading(getString(R.string.notification_settings)));
        space(body, 10);
        LinearLayout channels = card();
        int alarm = !access.alarms ? R.string.access_off : access.important
                ? R.string.alert_high : R.string.alert_low;
        channels.addView(row(R.drawable.ic_alarm, getString(R.string.alarm_channel), getString(alarm),
                v -> channel(WakeAlerts.ALARM)), line());
        divider(channels, 52);
        channels.addView(row(R.drawable.ic_wave, getString(R.string.listen_channel),
                getString(access.status ? R.string.access_on : R.string.access_off),
                v -> channel(WakeAlerts.LISTEN)), line());
        if (preferences.timed()) {
            divider(channels, 52);
            channels.addView(row(R.drawable.ic_time, getString(R.string.recovery_channel),
                    getString(access.recovery ? R.string.access_on : R.string.access_off),
                    v -> channel(ScheduleReceiver.ID)), line());
        }
        divider(channels, 52);
        Switch lock = toggle(R.drawable.ic_moon, getString(R.string.lock_screen_alarm), access.lockRequested);
        lock.setOnCheckedChangeListener((button, checked) -> {
            preferences.lockScreenAlarm(checked);
            refresh();
            if (checked && access.important && !access.fullScreen) fullScreenSettings();
        });
        channels.addView(lock, line());
        if (access.lockRequested && !access.fullScreen) {
            divider(channels, 52);
            channels.addView(row(R.drawable.ic_shield, getString(R.string.full_screen_access),
                    getString(R.string.allow), v -> fullScreenSettings()), line());
        }
        body.addView(channels, line());
        if (access.notifications && !access.important) hint(R.string.alert_high_hint, true);
        if (access.lockRequested && !access.fullScreen) hint(R.string.lock_no_access, true);
        hint(R.string.alert_hint, false);
        space(body, 18);
        body.addView(button(getString(R.string.lock_test), R.drawable.ic_moon, true, v -> test(true)), line());
        hint(R.string.lock_test_hint, false);
        space(body, 16);
        body.addView(button(getString(R.string.test_alert), R.drawable.ic_notice, false, v -> test(false)), line());
        hint(R.string.test_hint, false);
    }

    private void hint(int id, boolean attention) {
        space(body, 9);
        TextView text = paragraph(getString(id));
        if (attention) text.setTextColor(GOLD);
        body.addView(text, line());
    }

    private void microphoneSettings(WakeAlerts.Access access, boolean asked) {
        if (!access.microphone && !asked) {
            preferences.store.edit().putBoolean("askedMic", true).apply();
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_ACCESS);
        } else if (access.muted && Build.VERSION.SDK_INT >= 31) {
            launch(new Intent(Settings.ACTION_PRIVACY_SETTINGS));
        } else settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
    }

    private boolean canRequestNotifications() {
        return Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !preferences.store.getBoolean("askedNotice", false);
    }

    private void notificationSettings() {
        if (Build.VERSION.SDK_INT >= 33 && canRequestNotifications()) {
            preferences.store.edit().putBoolean("askedNotice", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_ACCESS);
        } else {
            launch(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
    }

    private void channel(String id) {
        if (!new WakeAlerts.Access(this).notifications) {
            notificationSettings();
            return;
        }
        launch(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                .putExtra(Settings.EXTRA_CHANNEL_ID, id));
    }

    private void fullScreenSettings() {
        if (Build.VERSION.SDK_INT >= 34) {
            launch(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                    Uri.fromParts("package", getPackageName(), null)));
        }
    }

    private void launch(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException noPage) {
            settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        }
    }

    private void test(boolean lockPreview) {
        MonitorService.Session session = MonitorService.active();
        if (session != null && session.mode == MonitorService.Mode.RINGING) {
            startActivity(WakeAlerts.home(this));
            return;
        }
        if (!WakeAlerts.test(this, lockPreview)) {
            channel(WakeAlerts.ALARM);
        } else {
            toast(getString(lockPreview ? R.string.lock_test_sent : R.string.test_sent));
        }
    }
}
