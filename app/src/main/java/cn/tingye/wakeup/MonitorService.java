package cn.tingye.wakeup;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.lang.ref.WeakReference;
import java.util.concurrent.TimeUnit;

/** A foreground session started by the user, or by an explicit opt-in on eligible devices. */
public final class MonitorService extends Service implements Microphone.Listener {
    static final String START = "cn.tingye.action.START";
    static final String BOOT_START = "cn.tingye.action.BOOT_START";
    static final String STOP = "cn.tingye.action.STOP";
    static final String QUIET = "cn.tingye.action.QUIET";
    static final String RESUME = "cn.tingye.action.RESUME";
    static final int REST_SECONDS = 30;
    private static final int ONGOING = 17;
    private static final int ALERT = 18;

    enum Mode { WAITING, CONNECTING, LISTENING, INTERRUPTED, RINGING, REST }

    /** Process-local UI state. Only written on the main thread. */
    static final class Session {
        long start;
        long elapsedStart;
        Rule rule;
        final boolean timed;
        ListeningWindow window;
        ListeningWindow.Slot slot;
        Mode mode = Mode.WAITING;
        int message;
        Microphone input;
        long until;
        int rings;
        Session(Preferences prefs) {
            rule = prefs.rule();
            timed = prefs.timed();
            window = prefs.window();
        }

        int remaining() {
            return (int) Math.max(0, (until - SystemClock.elapsedRealtime() + 999) / 1000);
        }
    }

    private static Session session;
    private static WeakReference<MonitorService> running = new WeakReference<>(null);
    private static int failure;
    static boolean busy() { return session != null && session.mode != Mode.WAITING; }
    static boolean recheckWindow() {
        MonitorService service = running.get();
        if (service == null || session == null || !session.timed) return false;
        service.syncClock();
        return true;
    }
    static Session active() { return session; }
    static int takeFailure() {
        int reason = failure;
        failure = 0;
        return reason;
    }

    static void command(Context context, String action) {
        Intent intent = new Intent(context, MonitorService.class).setAction(action);
        if (START.equals(action) || BOOT_START.equals(action)) context.startForegroundService(intent);
        else if (session != null) context.startService(intent);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable endAlarm = this::quiet;
    private final Runnable resume = this::listen;
    private final Runnable renew = this::holdCpu;
    private final Runnable edgeReached = this::syncClock;
    private Context labels;
    private Preferences prefs;
    private NotificationManager notices;
    private NightHistory history;
    private PowerManager.WakeLock cpu;
    private WakePlayer player;
    private Vibrator vibration;
    private boolean screenReceiverActive;
    private final BroadcastReceiver screenChanges = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (session != null && session.mode == Mode.RINGING) refresh();
        }
    };

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        prefs = new Preferences(this);
        history = new NightHistory(this);
        notices = getSystemService(NotificationManager.class);
        vibration = getSystemService(Vibrator.class);
        prepareChannels();
    }

    private void prepareChannels() {
        labels = AppLanguage.localized(this);
        WakeAlerts.prepare(labels);
    }

    /** Restore the live controls after a notification permission change, without touching audio. */
    static void refreshControls() {
        MonitorService service = running.get();
        if (service != null && session != null) service.refresh();
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        languageChanged();
    }

    static void languageChanged() {
        MonitorService service = running.get();
        if (service == null || session == null) return;
        // Keep recorder, playback, wake lock and counters intact during a language switch.
        service.prepareChannels();
        service.refresh();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? "" : intent.getAction();
        if (BOOT_START.equals(action)) {
            if (session == null) {
                // Recheck consent and permissions at delivery, even if the receiver already did.
                if (prefs.bootStart() && ScheduleStart.ready(this, new WakeAlerts.Access(this))) begin();
                else stopSelf(startId);
                if (session == null && prefs.bootStart()) ScheduleReceiver.remind(this);
            }
        } else if (START.equals(action)) {
            if (session == null) begin();
        } else if (session == null) {
            stopSelf(startId);
        } else if (STOP.equals(action)) {
            finishSession(true);
        } else if (QUIET.equals(action)) {
            quiet();
        } else if (RESUME.equals(action) && session.mode == Mode.REST) {
            listen();
        }
        return START_NOT_STICKY;
    }

    private void begin() {
        failure = 0;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            failure = R.string.mic_required;
            stopSelf();
            return;
        }
        session = new Session(prefs);
        running = new WeakReference<>(this);
        try {
            Notification starting = ongoingNotification();
            // On Android 11+ both types are declared while the launching activity is visible.
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(ONGOING, starting, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                        | ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else if (Build.VERSION.SDK_INT == 29) {
                startForeground(ONGOING, starting, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(ONGOING, starting);
            }
            PowerManager power = getSystemService(PowerManager.class);
            cpu = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TingYe:Monitoring");
            cpu.setReferenceCounted(false);
            if (session.timed) {
                prefs.setArmed(true);
                ScheduleReceiver.clearReminder(this);
            } else {
                ScheduleReceiver.disarm(this);
            }
            syncClock();
        } catch (RuntimeException cannotStart) {
            failure = R.string.service_start_failed;
            finishSession(false);
        }
    }

    /** The visible standby service has no recorder and holds no wake lock. */
    private void syncClock() {
        if (session == null) return;
        main.removeCallbacks(edgeReached);
        boolean shouldListen = true;
        if (session.timed) {
            session.window = prefs.window();
            ListeningWindow.Slot slot = session.window.now();
            session.slot = slot;
            shouldListen = slot.active;
            if (shouldListen && session.input != null) session.input.restrictTo(slot);
            long next = slot.nextChange();
            ScheduleReceiver.schedule(this, next);
            // AlarmManager covers sleep; this in-process timer covers an awake
            // phone when exact alarm access is off. Clock-change broadcasts
            // recompute both from local time, including overnight windows.
            main.postDelayed(edgeReached, Math.max(100, next - System.currentTimeMillis()));
        }
        if (shouldListen && session.mode == Mode.WAITING) {
            session.mode = Mode.CONNECTING;
            session.rule = prefs.rule();
            session.start = System.currentTimeMillis();
            session.elapsedStart = SystemClock.elapsedRealtime();
            session.rings = 0;
            history.start(session.start);
            holdCpu();
            listen();
        } else if (!shouldListen && session.mode != Mode.WAITING) {
            releaseNight(true);
            session.mode = Mode.WAITING;
            session.message = 0;
            refresh();
        } else {
            refresh();
        }
    }

    private boolean withinWindow() {
        if (session == null) return false;
        if (session.timed && !session.window.now().active) {
            syncClock();
            return false;
        }
        return true;
    }

    private void holdCpu() {
        cpu.acquire(TimeUnit.HOURS.toMillis(12));
        main.postDelayed(renew, TimeUnit.HOURS.toMillis(10));
    }

    private void listen() {
        if (!withinWindow()) return;
        main.removeCallbacks(resume);
        session.mode = Mode.CONNECTING;
        session.message = 0;
        session.input = new Microphone(this, session.rule, false, this);
        session.input.restrictTo(session.slot);
        session.input.start();
        refresh();
    }

    @Override public void windowEnded(Microphone source) {
        if (session == null || session.input != source) return;
        source.close();
        session.input = null;
        syncClock();
        // A clock or settings change can already have opened a different
        // window while the old input was shutting down.
        if (session != null && session.mode != Mode.WAITING) listen();
    }

    @Override public void healthChanged(Microphone source, Microphone.Health status) {
        if (session == null || session.input != source) return;
        if (status == Microphone.Health.NO_PERMISSION) {
            failure = R.string.mic_revoked;
            history.interrupted(session.start);
            finishSession(true);
            return;
        }
        if (status == Microphone.Health.READY) {
            session.mode = Mode.LISTENING;
            session.message = 0;
        } else {
            if (session.mode != Mode.INTERRUPTED) history.interrupted(session.start);
            session.mode = Mode.INTERRUPTED;
            session.message = status == Microphone.Health.MUTED
                    ? R.string.mic_muted
                    : R.string.mic_retry;
        }
        refresh();
    }

    @Override public void triggered(Microphone source) {
        if (session == null || session.input != source || session.mode != Mode.LISTENING
                || !withinWindow()) return;
        // Release the recorder before playback. The alarm cannot retrigger itself.
        session.input.close();
        session.input = null;
        session.mode = Mode.RINGING;
        session.rings++;
        session.message = 0;
        history.triggered(session.start);
        long duration = prefs.ringSeconds() * 1000L;
        session.until = SystemClock.elapsedRealtime() + duration;
        main.postDelayed(endAlarm, duration);
        watchScreen();
        refresh();
        if (prefs.vibrate()) vibrate();
        player = new WakePlayer(this, (message, failed) -> {
            if (session == null || session.mode != Mode.RINGING) return;
            session.message = message;
            refresh();
        });
        player.play(new TrackLibrary(this).selected());
    }

    @SuppressWarnings("deprecation")
    private void vibrate() {
        if (vibration == null || !vibration.hasVibrator()) return;
        try {
            VibrationEffect rhythm = VibrationEffect.createWaveform(
                    new long[]{0, 350, 250, 350, 2000}, 0);
            vibration.vibrate(rhythm, WakePlayer.ALARM_AUDIO);
        } catch (RuntimeException ignored) { }
    }

    private void quiet() {
        if (session == null || session.mode != Mode.RINGING || !withinWindow()) return;
        stopPlayback();
        session.mode = Mode.REST;
        session.message = 0;
        session.until = SystemClock.elapsedRealtime() + REST_SECONDS * 1000L;
        main.postDelayed(resume, REST_SECONDS * 1000L);
        refresh();
    }

    private void watchScreen() {
        // The phone may lock or unlock while the same alarm is still playing.
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        try {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenChanges, filter, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(screenChanges, filter);
            screenReceiverActive = true;
        } catch (SecurityException restricted) {
            // The explicit quiet action remains available even if the tap target cannot be refreshed.
        }
    }

    private void stopPlayback() {
        if (screenReceiverActive) {
            unregisterReceiver(screenChanges);
            screenReceiverActive = false;
        }
        main.removeCallbacks(endAlarm);
        if (player != null) {
            player.close();
            player = null;
        }
        if (vibration != null) {
            try { vibration.cancel(); } catch (RuntimeException ignored) { }
        }
        notices.cancel(ALERT);
    }

    private void releaseNight(boolean normal) {
        main.removeCallbacks(resume);
        main.removeCallbacks(renew);
        if (session != null) {
            if (session.input != null) {
                session.input.close();
                session.input = null;
            }
            if (session.start != 0) {
                if (normal) history.end(session.start);
                else history.interrupted(session.start);
                session.start = 0;
            }
        }
        stopPlayback();
        if (cpu != null && cpu.isHeld()) cpu.release();
    }

    private void finishSession(boolean normal) {
        main.removeCallbacksAndMessages(null);
        releaseNight(normal);
        running.clear();
        session = null;
        cpu = null;
        if (normal) ScheduleReceiver.disarm(this);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() {
        if (running.get() == this && session != null) {
            main.removeCallbacksAndMessages(null);
            releaseNight(false);
            running.clear();
            session = null;
            if (prefs.armed()) ScheduleReceiver.remind(this);
        }
        super.onDestroy();
    }

    private Notification ongoingNotification() {
        return ongoingNotification(false);
    }

    private Notification ongoingNotification(boolean lockedAlarm) {
        String title;
        String body;
        switch (session.mode) {
            case WAITING:
                title = labels.getString(session.timed ? R.string.standby_notice : R.string.connecting);
                body = session.timed ? labels.getString(R.string.listen_daily, Labels.window(labels, session.window)) : labels.getString(R.string.processed_here);
                break;
            case LISTENING:
                title = labels.getString(R.string.listening);
                body = labels.getString(R.string.notice_rule, Labels.rule(labels, session.rule))
                        + (session.timed ? " · " + labels.getString(R.string.notice_end, ListeningWindow.time(session.window.end)) : "");
                break;
            case INTERRUPTED:
                title = labels.getString(R.string.interrupted);
                body = labels.getString(session.message);
                break;
            case RINGING:
                title = labels.getString(lockedAlarm ? R.string.lock_title : R.string.alarm_playing);
                body = labels.getString(lockedAlarm ? R.string.lock_notice : R.string.listen_paused);
                break;
            case REST:
                title = labels.getString(R.string.music_stopped);
                body = labels.getResources().getQuantityString(R.plurals.notice_resume, REST_SECONDS, REST_SECONDS);
                break;
            default:
                title = labels.getString(R.string.connecting);
                body = labels.getString(R.string.processed_here);
        }
        Notification.Builder n = new Notification.Builder(this, WakeAlerts.LISTEN)
                .setSmallIcon(R.drawable.ic_status).setColor(0xFF738ED8)
                .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setContentIntent(WakeAlerts.ringTap(this, lockedAlarm)).setContentTitle(title).setContentText(body);
        if (Build.VERSION.SDK_INT >= 31) {
            n.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        if (session.mode == Mode.RINGING) n.addAction(WakeAlerts.control(labels, R.string.awake, QUIET));
        if (session.mode == Mode.REST) n.addAction(WakeAlerts.control(labels, R.string.resume_short, RESUME));
        return n.addAction(WakeAlerts.control(labels,
                session.timed ? R.string.disable_schedule : R.string.stop_listening, STOP)).build();
    }

    @SuppressLint("MissingPermission") // A user can disable notifications without disabling the microphone service.
    private void refresh() {
        if (session == null || !notices.areNotificationsEnabled()) return;
        try {
            boolean lockedAlarm = session.mode == Mode.RINGING && ScheduleStart.locked(this);
            notices.notify(ONGOING, ongoingNotification(lockedAlarm));
            if (session.mode == Mode.RINGING) {
                notices.cancel(WakeAlerts.TEST_ID);
                int message = session.message;
                if (message == 0 && getSystemService(AudioManager.class)
                        .getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
                    message = R.string.silent_notice;
                }
                notices.notify(ALERT, WakeAlerts.alarm(labels, session.timed, message, lockedAlarm));
            }
        } catch (SecurityException disabled) {
            // Playback and the in-app stop button remain usable.
        }
    }
}
