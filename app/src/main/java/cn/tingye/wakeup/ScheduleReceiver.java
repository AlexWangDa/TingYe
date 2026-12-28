package cn.tingye.wakeup;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Restores reminders. Only Android 8–10 support a separately opted-in start at boot. */
public final class ScheduleReceiver extends BroadcastReceiver {
    private static final int REMINDER = 37;
    static final String ID = "schedule_recovery";
    static final String RECOVER = "cn.tingye.action.RECOVER";
    private static final String BOUNDARY = "cn.tingye.action.BOUNDARY";

    static boolean precise(Context context) {
        return Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    private static PendingIntent edge(Context context) {
        return PendingIntent.getBroadcast(context, 21,
                new Intent(context, ScheduleReceiver.class).setAction(BOUNDARY),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void schedule(Context context, long time) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        PendingIntent boundary = edge(context);
        if (precise(context)) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, boundary);
                return;
            } catch (SecurityException changed) {
                // The user can revoke special access between the check and use.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, boundary);
    }

    static void clearReminder(Context context) {
        context.getSystemService(NotificationManager.class).cancel(REMINDER);
    }

    static void disarm(Context context) {
        new Preferences(context).setArmed(false);
        context.getSystemService(AlarmManager.class).cancel(edge(context));
        clearReminder(context);
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (WakeAlerts.DISMISS_TEST.equals(intent.getAction())) {
            context.getSystemService(NotificationManager.class).cancel(WakeAlerts.TEST_ID);
            return;
        }
        Preferences prefs = new Preferences(context);
        boolean boot = Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction());
        if (!prefs.armed() && !(boot && prefs.autoOpen())) return;
        if (MonitorService.recheckWindow()) return;
        if (boot && prefs.autoOpen()) {
            if (prefs.bootStart()) {
                WakeAlerts.prepare(AppLanguage.localized(context));
                if (ScheduleStart.ready(context, new WakeAlerts.Access(context))) {
                    try {
                        MonitorService.command(context, MonitorService.BOOT_START);
                        return;
                    } catch (RuntimeException restricted) {
                        // Vendor restrictions can still block an otherwise eligible start.
                    }
                }
            } else if (!prefs.bootReminder()) {
                clearReminder(context);
                return;
            }
        }
        ListeningWindow.Slot slot = prefs.window().now();
        if (prefs.armed()) schedule(context, slot.nextChange());
        if (slot.active || boot
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            remind(context);
        } else {
            clearReminder(context);
        }
    }

    static void updateReminderLanguage(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) return;
        for (android.service.notification.StatusBarNotification n : manager.getActiveNotifications()) {
            if (n.getId() != REMINDER) continue;
            CharSequence title = n.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE);
            int expected = new Preferences(context).autoOpen() ? R.string.auto_recovery_title : R.string.recovery_title;
            if (!context.getString(expected).equals(title)) remind(context);
            break;
        }
    }

    @SuppressLint("MissingPermission")
    static void remind(Context context) {
        context = AppLanguage.localized(context);
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) return;
        manager.createNotificationChannel(new NotificationChannel(ID, context.getString(R.string.recovery_channel),
                NotificationManager.IMPORTANCE_DEFAULT));
        boolean automatic = new Preferences(context).autoOpen();
        Intent show = WakeAlerts.home(context).setAction(RECOVER);
        PendingIntent open = PendingIntent.getActivity(context, REMINDER, show,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            manager.notify(REMINDER, new Notification.Builder(context, ID)
                    .setSmallIcon(R.drawable.ic_status).setAutoCancel(true).setOnlyAlertOnce(true)
                    .setContentTitle(context.getString(automatic ? R.string.auto_recovery_title : R.string.recovery_title))
                    .setContentText(context.getString(automatic ? R.string.auto_recovery_body : R.string.recovery_body))
                    .setContentIntent(open).build());
        } catch (SecurityException disabled) { /* user disabled notifications */ }
    }
}
