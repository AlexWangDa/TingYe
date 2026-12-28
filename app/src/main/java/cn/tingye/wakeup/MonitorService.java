package cn.tingye.wakeup;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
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

/** A user-started foreground session. System broadcasts never start a new recorder service. */
public final class MonitorService extends Service implements Microphone.Listener {
    static final String START = "cn.tingye.action.START";
    static final String STOP = "cn.tingye.action.STOP";
    static final String QUIET = "cn.tingye.action.QUIET";
    static final String RESUME = "cn.tingye.action.RESUME";
    static final int REST_SECONDS = 30;
    static final String CHANNEL_LISTEN = "listen";
    static final String CHANNEL_ALARM = "alarm";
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
        String message = "";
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
    private static String failure;
    static boolean busy() { return session != null && session.mode != Mode.WAITING; }
    static boolean recheckWindow() {
        MonitorService service = running.get();
        if (service == null || session == null || !session.timed) return false;
        service.syncClock();
        return true;
    }
    static Session active() { return session; }
    static String takeFailure() {
        String reason = failure;
        failure = null;
        return reason;
    }

    static void command(Context context, String action) {
        Intent intent = new Intent(context, MonitorService.class).setAction(action);
        if (START.equals(action)) context.startForegroundService(intent);
        else if (session != null) context.startService(intent);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable endAlarm = this::quiet;
    private final Runnable resume = this::listen;
    private final Runnable renew = this::holdCpu;
    private final Runnable edgeReached = this::syncClock;
    private Preferences prefs;
    private NotificationManager notices;
    private NightHistory history;
    private PowerManager.WakeLock cpu;
    private WakePlayer player;
    private Vibrator vibration;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        prefs = new Preferences(this);
        history = new NightHistory(this);
        notices = getSystemService(NotificationManager.class);
        vibration = getSystemService(Vibrator.class);
        NotificationChannel background = new NotificationChannel(CHANNEL_LISTEN, "监听状态",
                NotificationManager.IMPORTANCE_LOW);
        background.setDescription("显示麦克风状态，随时停止监听");
        background.setShowBadge(false);
        background.setSound(null, null);
        notices.createNotificationChannel(background);
        NotificationChannel alarm = new NotificationChannel(CHANNEL_ALARM, "唤醒提醒",
                NotificationManager.IMPORTANCE_HIGH);
        alarm.setDescription("音乐响起时，可从通知停止音乐或结束监听");
        // MediaPlayer handles the sound exactly once on the alarm stream.
        alarm.setSound(null, null);
        alarm.enableVibration(false);
        alarm.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        notices.createNotificationChannel(alarm);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? "" : intent.getAction();
        if (START.equals(action)) {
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
        failure = null;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            failure = "请允许使用麦克风后重试";
            stopSelf();
            return;
        }
        session = new Session(prefs);
        running = new WeakReference<>(this);
        try {
            Notification starting = ongoingNotification();
            // Both types are declared while the launching activity is visible.
            // Later ringing and re-arming stay inside this same user-started service.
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
            failure = "无法启动监听，请回到应用前台并检查麦克风权限";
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
            session.message = "";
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
        session.message = "";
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
            failure = "麦克风权限已关闭，监听已结束";
            history.interrupted(session.start);
            finishSession(true);
            return;
        }
        if (status == Microphone.Health.READY) {
            session.mode = Mode.LISTENING;
            session.message = "";
        } else {
            if (session.mode != Mode.INTERRUPTED) history.interrupted(session.start);
            session.mode = Mode.INTERRUPTED;
            session.message = status == Microphone.Health.MUTED
                    ? "收不到声音，请检查麦克风开关或通话状态"
                    : "麦克风暂不可用，正在自动重试";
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
        session.message = "";
        history.triggered(session.start);
        long duration = prefs.ringSeconds() * 1000L;
        session.until = SystemClock.elapsedRealtime() + duration;
        main.postDelayed(endAlarm, duration);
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
        session.message = "";
        session.until = SystemClock.elapsedRealtime() + REST_SECONDS * 1000L;
        main.postDelayed(resume, REST_SECONDS * 1000L);
        refresh();
    }

    private void stopPlayback() {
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

    private PendingIntent button(String action) {
        return PendingIntent.getService(this, 0, new Intent(this, MonitorService.class).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private PendingIntent open(boolean alarm) {
        Intent intent = new Intent(this, alarm ? AlarmActivity.class : MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(this, alarm ? 2 : 1, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification.Action action(String label, String command) {
        return new Notification.Action.Builder(null, label, button(command)).build();
    }

    private Notification.Builder notice(boolean alarm) {
        Notification.Builder result = new Notification.Builder(this, alarm ? CHANNEL_ALARM : CHANNEL_LISTEN)
                .setSmallIcon(R.drawable.ic_status).setColor(0xFF738ED8)
                .setOngoing(true).setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(alarm ? Notification.CATEGORY_ALARM : Notification.CATEGORY_SERVICE)
                .setContentIntent(open(alarm)).setShowWhen(false);
        if (Build.VERSION.SDK_INT >= 31 && !alarm) {
            result.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return result;
    }

    private Notification ongoingNotification() {
        String title;
        String body;
        switch (session.mode) {
            case WAITING:
                title = session.timed ? "定时待机 · 麦克风已关闭" : "正在连接麦克风";
                body = session.timed ? "每天 " + session.window.fullLabel() + " 监听" : "声音仅在本机处理";
                break;
            case LISTENING:
                title = "正在监听";
                body = "较大声响达到 " + session.rule.summary() + " 时响铃"
                        + (session.timed ? " · " + ListeningWindow.time(session.window.end) + " 结束" : "");
                break;
            case INTERRUPTED:
                title = "监听暂时中断";
                body = session.message;
                break;
            case RINGING:
                title = "正在唤醒";
                body = "已暂停监听";
                break;
            case REST:
                title = "音乐已停止";
                body = REST_SECONDS + " 秒后自动恢复监听";
                break;
            default:
                title = "正在连接麦克风";
                body = "声音仅在本机处理";
        }
        Notification.Builder n = notice(false).setContentTitle(title).setContentText(body);
        if (session.mode == Mode.RINGING) n.addAction(action("我醒了", QUIET));
        if (session.mode == Mode.REST) n.addAction(action("立即恢复", RESUME));
        return n.addAction(action(session.timed ? "关闭定时监听" : "结束监听", STOP)).build();
    }

    @SuppressLint("MissingPermission") // A user can disable notifications without disabling the microphone service.
    private void refresh() {
        if (session == null || !notices.areNotificationsEnabled()) return;
        try {
            notices.notify(ONGOING, ongoingNotification());
            if (session.mode == Mode.RINGING) {
                String body = session.message;
                if (body.isEmpty()) {
                    body = getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_ALARM) == 0
                            ? "闹钟音量为零，请检查声音设置"
                            : "点「我醒了」停铃，稍后自动继续监听";
                }
                notices.notify(ALERT, notice(true).setContentTitle("听夜 · 唤醒提醒")
                        .setContentText(body)
                        .addAction(action("我醒了", QUIET))
                        .addAction(action(session.timed ? "关闭定时监听" : "结束监听", STOP)).build());
            }
        } catch (SecurityException disabled) {
            // Playback and the in-app stop button remain usable.
        }
    }
}
