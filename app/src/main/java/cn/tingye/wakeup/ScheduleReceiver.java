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

/**
 * Service loss, time changes and reboots never grant permission to open a
 * microphone. An armed but stopped schedule can only post a user reminder.
 */
public final class ScheduleReceiver extends BroadcastReceiver {
    private static final int REMINDER = 37;
    private static final String ID = "schedule_recovery";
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
        if (!prefs.armed()) return;
        if (MonitorService.recheckWindow()) return;
        ListeningWindow.Slot slot = prefs.window().now();
        schedule(context, slot.nextChange());
        if (slot.active || Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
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
            if (!context.getString(R.string.recovery_title).equals(title)) remind(context);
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
        Intent show = new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent open = PendingIntent.getActivity(context, REMINDER, show,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            manager.notify(REMINDER, new Notification.Builder(context, ID)
                    .setSmallIcon(R.drawable.ic_status).setAutoCancel(true).setOnlyAlertOnce(true)
                    .setContentTitle(context.getString(R.string.recovery_title))
                    .setContentText(context.getString(R.string.recovery_body))
                    .setContentIntent(open).build());
        } catch (SecurityException disabled) { /* user disabled notifications */ }
    }
}
