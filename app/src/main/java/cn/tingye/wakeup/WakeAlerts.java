package cn.tingye.wakeup;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Build;

/** Notification channels and controls shared by the home screen, settings and alarm service. */
final class WakeAlerts {
    static final String LISTEN = "listen";
    static final String ALARM = "alarm";
    static final String DISMISS_TEST = "cn.tingye.action.DISMISS_TEST";
    static final int TEST_ID = 19;
    private static final int FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;

    private WakeAlerts() { }

    static void prepare(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel background = new NotificationChannel(LISTEN,
                context.getString(R.string.listen_channel), NotificationManager.IMPORTANCE_LOW);
        background.setDescription(context.getString(R.string.listen_description));
        background.setShowBadge(false);
        background.setSound(null, null);
        manager.createNotificationChannel(background);
        // Reuse the original channel IDs. Android retains the user's chosen alert behavior.
        NotificationChannel alarm = new NotificationChannel(ALARM,
                context.getString(R.string.alarm_channel), NotificationManager.IMPORTANCE_HIGH);
        alarm.setDescription(context.getString(R.string.alarm_description));
        // Only the alarm player and optional vibration pattern make noise.
        alarm.setSound(null, null);
        alarm.enableVibration(false);
        alarm.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(alarm);
    }

    /** Snapshot for a foreground check. Never opens the microphone or starts a service. */
    static final class Access {
        final boolean microphone;
        final boolean muted;
        final boolean notifications;
        final boolean alarms;
        final boolean important;
        final boolean status;
        final boolean fullScreen;
        final boolean lockRequested;

        Access(Context context) {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            microphone = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED;
            muted = microphone && context.getSystemService(AudioManager.class).isMicrophoneMute();
            notifications = manager.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 33 ||
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                            == PackageManager.PERMISSION_GRANTED);
            int alarm = importance(manager, ALARM);
            alarms = notifications && alarm > NotificationManager.IMPORTANCE_NONE;
            important = alarms && alarm >= NotificationManager.IMPORTANCE_HIGH;
            status = notifications && importance(manager, LISTEN) > NotificationManager.IMPORTANCE_NONE;
            lockRequested = new Preferences(context).lockScreenAlarm();
            fullScreen = Build.VERSION.SDK_INT < 34 || manager.canUseFullScreenIntent();
        }

        private static int importance(NotificationManager manager, String id) {
            NotificationChannel channel = manager.getNotificationChannel(id);
            return channel == null ? NotificationManager.IMPORTANCE_NONE : channel.getImportance();
        }

        int prompt() {
            if (!microphone && !notifications) return R.string.access_both_off;
            if (!microphone) return R.string.access_mic_off;
            if (muted) return R.string.access_muted;
            if (!notifications) return R.string.access_notice_off;
            if (!alarms) return R.string.access_alarms_off;
            if (!important) return R.string.access_quiet;
            if (!status) return R.string.access_status_off;
            if (lockRequested && !fullScreen) return R.string.access_lock_off;
            return 0;
        }
    }

    static Intent home(Context context) {
        return new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    static PendingIntent open(Context context) {
        return PendingIntent.getActivity(context, 1, home(context), FLAGS);
    }

    private static Notification.Builder base(Context context, int title, String text) {
        return new Notification.Builder(context, ALARM)
                .setSmallIcon(R.drawable.ic_status).setColor(0xFFDE9550)
                .setCategory(Notification.CATEGORY_ALARM).setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentTitle(context.getString(title)).setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open(context));
    }

    static Notification.Action control(Context context, int label, String command) {
        Intent intent = new Intent(context, MonitorService.class).setAction(command);
        PendingIntent target = PendingIntent.getService(context, 0, intent, FLAGS);
        return new Notification.Action.Builder(null, context.getString(label), target).build();
    }

    static Notification alarm(Context context, boolean timed, int message) {
        Access access = new Access(context);
        String text = context.getString(R.string.awake_notice);
        if (message != 0) text = context.getString(message) + " " + text;
        Notification.Builder alarm = base(context, R.string.alarm_title, text)
                .setOngoing(true).setOnlyAlertOnce(true)
                .addAction(control(context, R.string.awake, MonitorService.QUIET))
                .addAction(new Notification.Action.Builder(null,
                        context.getString(R.string.open_home), open(context)).build())
                .addAction(control(context, timed ? R.string.disable_schedule : R.string.stop_listening,
                        MonitorService.STOP));
        if (access.lockRequested && access.important && access.fullScreen) {
            Intent show = new Intent(context, AlarmActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            alarm.setFullScreenIntent(PendingIntent.getActivity(context, 2, show, FLAGS), true);
        }
        return alarm.build();
    }

    @SuppressLint("MissingPermission") // Access verifies both app and channel permissions before posting.
    static boolean test(Context context) {
        if (!new Access(context).alarms) return false;
        Intent dismiss = new Intent(context, ScheduleReceiver.class).setAction(DISMISS_TEST);
        // The test has its own ID and no service or full-screen pending intent. It cannot stop a real alarm.
        Notification test = base(context, R.string.test_title, context.getString(R.string.test_notice))
                .setTimeoutAfter(20000).setAutoCancel(true)
                .addAction(new Notification.Action.Builder(null, context.getString(R.string.dismiss_test),
                        PendingIntent.getBroadcast(context, TEST_ID, dismiss, FLAGS)).build())
                .build();
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        try {
            manager.cancel(TEST_ID);
            manager.notify(TEST_ID, test);
            return true;
        } catch (SecurityException changed) {
            return false;
        }
    }
}
