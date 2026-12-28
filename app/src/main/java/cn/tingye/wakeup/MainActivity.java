package cn.tingye.wakeup;

import android.app.NotificationManager;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Locale;

public final class MainActivity extends MicActivity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable update = this::render;
    private MonitorService.Mode shown;
    private boolean built;
    private long startingUntil;
    private LevelView meter;
    private TextView subtitle;
    private TextView count;
    private TextView warning;
    private TextView currentMusic;
    private Button first;
    private NotificationManager notifications;
    private String displayedNote;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        notifications = getSystemService(NotificationManager.class);
        lake(true);
        toolbar.addView(brandMark(30));
        space(toolbar, 7);
        TextView brand = displayTitle("听夜", 21);
        brand.setGravity(Gravity.START);
        toolbar.addView(brand, weight());
        toolbar.addView(skyAction(R.drawable.ic_history, "监听记录", v -> open(HistoryActivity.class)));
        toolbar.addView(skyAction(R.drawable.ic_help, "使用指南", v -> open(GuideActivity.class)));
    }

    @Override protected void onResume() {
        super.onResume();
        built = false;
        ui.removeCallbacks(update);
        render();
    }

    @Override protected void onPause() {
        ui.removeCallbacks(update);
        super.onPause();
    }

    private void render() {
        MonitorService.Session session = MonitorService.active();
        MonitorService.Mode mode = session == null ? null : session.mode;
        if (!built || mode != shown) {
            built = true;
            shown = mode;
            body.removeAllViews();
            meter = null;
            warning = null;
            currentMusic = null;
            displayedNote = "";
            if (session == null) idle();
            else monitoring(session);
        }
        String failure = MonitorService.takeFailure();
        if (failure != null) {
            startingUntil = 0;
            toast(failure);
        }
        if (session != null) {
            startingUntil = 0;
            updateSession(session);
        } else {
            boolean waiting = SystemClock.elapsedRealtime() < startingUntil;
            if (!waiting) startingUntil = 0;
            if (first.isEnabled() == waiting) {
                first.setEnabled(!waiting);
                first.setAlpha(waiting ? .72f : 1f);
                label(first, waiting ? "正在启动…" : beginLabel(), R.drawable.ic_mic, INK);
            }
            updateWarnings();
        }
        ui.postDelayed(update, (session == null || mode == MonitorService.Mode.WAITING)
                && startingUntil == 0 ? 750 : 150);
    }

    private void title(String title, String hint) {
        TextView top = displayTitle(title, title.length() > 5 ? 25 : 30);
        body.addView(top, line());
        space(body, 8);
        subtitle = centered(hint, 14, SUB, false);
        body.addView(subtitle, line());
        space(body, 20);
    }

    private String beginLabel() {
        if (preferences.armed()) return "恢复定时监听";
        return preferences.timed() ? "开启定时监听" : "开始监听";
    }

    private void idle() {
        setVolumeControlStream(AudioManager.USE_DEFAULT_STREAM_TYPE);
        if (preferences.armed()) title("定时监听已中断", "麦克风已关闭，点下方按钮恢复");
        else title("今晚好梦", "多次听到较大声响时，播放音乐唤醒你");
        first = button(beginLabel(), R.drawable.ic_mic, true, v -> requestMic(true));
        first.setTag("start");
        body.addView(first, line());
        if (preferences.armed()) {
            body.addView(link("取消定时计划", 0, v -> {
                ScheduleReceiver.disarm(this);
                built = false;
                ui.removeCallbacks(update);
                render();
            }), line());
        }
        controls();
    }

    private void controls() {
        warning = centered("", 14, GOLD, false);
        warning.setMinHeight(dp(48));
        warning.setBackground(ripple(CLEAR, 16));
        warning.setOnClickListener(v -> {
            if (alarmVolume() == 0) settings(Settings.ACTION_SOUND_SETTINGS);
            else if (!notifications.areNotificationsEnabled()) settings(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            else whenIdle(ScheduleActivity.class);
        });
        body.addView(warning, line());
        updateWarnings();
        space(body, 10);
        LinearLayout settings = horizontal();
        settings.addView(heading("唤醒设置"), weight());
        Button test = link("声音测试", R.drawable.ic_wave, v -> {
            if (!MonitorService.busy() && first.isEnabled()) {
                startActivity(new Intent(this, RulesActivity.class).putExtra(RulesActivity.TEST, true));
            }
        });
        settings.addView(test);
        body.addView(settings, line());
        space(body, 4);
        LinearLayout card = card();
        View.OnClickListener edit = v -> whenIdle(ScheduleActivity.class);
        card.addView(preferences.timed() ? hours(preferences.window(), edit)
                : row(R.drawable.ic_time, "监听时段", "手动启停", edit), line());
        divider(card, 52);
        card.addView(row(R.drawable.ic_tuning, "触发规则", preferences.rule().summary(),
                v -> whenIdle(RulesActivity.class)), line());
        divider(card, 52);
        card.addView(row(R.drawable.ic_music, "唤醒音乐", new TrackLibrary(this).selected().title,
                v -> whenIdle(MusicActivity.class)), line());
        Vibrator vibrator = getSystemService(Vibrator.class);
        if (vibrator != null && vibrator.hasVibrator()) {
            divider(card, 52);
            Switch toggle = toggle(R.drawable.ic_vibrate, "同时振动", preferences.vibrate());
            toggle.setOnCheckedChangeListener((v, on) -> preferences.vibrate(on));
            card.addView(toggle, line());
        }
        body.addView(card, line());
        privacy();
    }

    /** The entire time strip opens the same editor, including both endpoints. */
    private View hours(ListeningWindow window, View.OnClickListener edit) {
        if (largeFont()) return row(R.drawable.ic_time, "监听时段", window.fullLabel(), edit);
        LinearLayout box = vertical();
        box.setBackground(ripple(CLEAR, 14));
        box.setPadding(dp(17), dp(15), dp(13), dp(13));
        LinearLayout info = horizontal();
        info.addView(icon(R.drawable.ic_time, GOLD, 22));
        space(info, 13);
        TextView name = text("监听时段", 16, TEXT, false);
        decorative(name);
        info.addView(name, weight());
        TextView duration = text("每天 " + TimeBand.length(window), 13, SUB, false);
        decorative(duration);
        info.addView(duration);
        space(info, 5);
        info.addView(icon(R.drawable.ic_right, MUTED, 17));
        box.addView(info, line());
        space(box, 9);
        LinearLayout clocks = horizontal();
        clocks.setPadding(0, 0, dp(4), 0);
        int size = widthDp() < 355 ? 24 : 27;
        TextView start = clockText(window.start, size);
        decorative(start);
        clocks.addView(start);
        space(clocks, 10);
        clocks.addView(new TimeBand(this, window, true), new LinearLayout.LayoutParams(0, dp(30), 1f));
        space(clocks, 10);
        if (window.end < window.start) {
            TextView tomorrow = text("次日", 12, SUB, false);
            tomorrow.setPadding(0, dp(6), 0, 0);
            decorative(tomorrow);
            clocks.addView(tomorrow);
            space(clocks, 6);
        }
        TextView end = clockText(window.end, size);
        decorative(end);
        clocks.addView(end);
        box.addView(clocks, line());
        asButton(box, "监听时段，每天 " + window.fullLabel() + "，共 " + TimeBand.length(window), edit);
        return box;
    }

    private void whenIdle(Class<? extends NightActivity> next) {
        if (!MonitorService.busy() && first.isEnabled()) open(next);
    }

    private void privacy() {
        space(body, 17);
        TextView privacy = centered("声音仅在本机处理，不保存录音", 13, MUTED, false);
        leading(privacy, R.drawable.ic_shield, MUTED, 16, 6);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(WRAP, WRAP);
        p.gravity = Gravity.CENTER_HORIZONTAL;
        body.addView(privacy, p);
    }

    private void updateWarnings() {
        if (warning == null) return;
        boolean silent = alarmVolume() == 0;
        boolean hidden = preferences.store.getBoolean("askedNotice", false) && !notifications.areNotificationsEnabled();
        boolean inexact = shown == MonitorService.Mode.WAITING && !ScheduleReceiver.precise(this);
        warning.setVisibility(silent || hidden || inexact ? View.VISIBLE : View.GONE);
        String message = silent ? "闹钟音量为零，点此调整" : hidden
                ? "通知已关闭，点此开启锁屏操作" : "休眠时可能延迟，点此设置「准时启动」";
        if (!warning.getText().toString().equals(message)) warning.setText(message);
    }

    @Override void micGranted() {
        if (MonitorService.active() != null) return;
        if (alarmVolume() == 0) {
            dialog("闹钟音量为零", "现在可能听不见唤醒音乐。请先调高系统闹钟音量，再试听确认。")
                    .setPositiveButton("调整音量", (d, i) -> settings(Settings.ACTION_SOUND_SETTINGS))
                    .setNegativeButton("取消", null).show();
            return;
        }
        String caution = "";
        if (!notifications.areNotificationsEnabled()) {
            caution = "系统通知已关闭。可能看不到监听状态和停铃按钮，需回到应用内操作。";
        }
        if (notifications.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL) {
            caution += "\n勿扰模式可能限制响铃，请确认允许闹钟响铃。";
        }
        if (!caution.isEmpty()) {
            dialog("开始前请确认", caution.trim())
                    .setNegativeButton("检查设置", (d, i) -> settings(!notifications.areNotificationsEnabled()
                            ? Settings.ACTION_APP_NOTIFICATION_SETTINGS : Settings.ACTION_SOUND_SETTINGS))
                    .setPositiveButton("继续监听", (d, i) -> start()).show();
        } else start();
    }

    private void start() {
        if (MonitorService.active() != null || isFinishing()) return;
        try {
            MonitorService.command(this, MonitorService.START);
            startingUntil = SystemClock.elapsedRealtime() + 6000;
            ui.removeCallbacks(update);
            render();
        } catch (RuntimeException restricted) {
            toast("启动失败，请回到应用前台并检查麦克风权限");
        }
    }

    private void monitoring(MonitorService.Session session) {
        setVolumeControlStream(AudioManager.STREAM_ALARM);
        String stop = session.timed ? "关闭定时监听" : "结束监听";
        if (session.mode == MonitorService.Mode.WAITING) {
            title("定时待机", "麦克风已关闭，" + ListeningWindow.time(session.window.start) + " 自动开始");
            first = button(stop, R.drawable.ic_stop, false, v -> MonitorService.command(this, MonitorService.STOP));
            first.setMinHeight(dp(58));
            body.addView(first, line());
            controls();
            return;
        }
        boolean ringing = session.mode == MonitorService.Mode.RINGING;
        boolean resting = session.mode == MonitorService.Mode.REST;
        boolean interrupted = session.mode == MonitorService.Mode.INTERRUPTED;
        String headline;
        switch (session.mode) {
            case RINGING: headline = "正在唤醒"; break;
            case REST: headline = "音乐已停止"; break;
            case INTERRUPTED: headline = "监听暂时中断"; break;
            case CONNECTING: headline = "正在连接麦克风"; break;
            default: headline = "正在监听";
        }
        title(headline, "");
        if (ringing || resting) {
            first = button(ringing ? "我醒了" : "立即恢复监听", ringing ? R.drawable.ic_sun : R.drawable.ic_mic,
                    true, v -> MonitorService.command(this, ringing ? MonitorService.QUIET : MonitorService.RESUME));
            if (ringing) first.setMinHeight(dp(68));
            body.addView(first, line());
            space(body, 10);
            body.addView(button(stop, R.drawable.ic_stop, false,
                    v -> MonitorService.command(this, MonitorService.STOP)), line());
            space(body, 16);
            currentMusic = centered("", 14, SUB, false);
            body.addView(currentMusic, line());
            return;
        }
        first = button(stop, R.drawable.ic_stop, false, v -> MonitorService.command(this, MonitorService.STOP));
        first.setMinHeight(dp(58));
        body.addView(first, line());
        space(body, 22);
        if (interrupted) {
            subtitle.setTextColor(GOLD);
            body.addView(paragraph("听夜会自动尝试恢复。请关闭其他正在使用麦克风的应用，并检查系统的麦克风开关。"));
            body.addView(link("查看使用指南", R.drawable.ic_help, v -> open(GuideActivity.class)));
        } else {
            LinearLayout live = card();
            live.setPadding(dp(18), dp(16), dp(18), dp(18));
            LinearLayout info = horizontal();
            info.addView(heading("实时音量"), weight());
            count = text("", 14, MINT, true);
            info.addView(count);
            live.addView(info, line());
            space(live, 9);
            meter = new LevelView(this, session.rule);
            live.addView(meter, new LinearLayout.LayoutParams(MATCH, dp(35)));
            space(live, 8);
            TextView rule = text("触发规则  " + session.rule.summary() + "     ·     已唤醒 " + session.rings + " 次",
                    14, SUB, false);
            live.addView(rule, line());
            body.addView(live, line());
        }
        if (session.timed) {
            space(body, 14);
            LinearLayout timer = card();
            timer.addView(hours(session.window, v -> open(ScheduleActivity.class)), line());
            body.addView(timer, line());
        }
        space(body, 12);
        warning = centered("", 14, GOLD, false);
        warning.setOnClickListener(v -> settings(Settings.ACTION_SOUND_SETTINGS));
        warning.setMinHeight(dp(48));
        body.addView(warning, line());
        privacy();
    }

    private void updateSession(MonitorService.Session s) {
        if (s.mode == MonitorService.Mode.WAITING) {
            updateWarnings();
            return;
        }
        String note;
        if (s.mode == MonitorService.Mode.RINGING) {
            note = "检测到多次较大声响，" + s.remaining() + " 秒后自动停铃";
            String info = s.message.isEmpty() ? "点「我醒了」停铃，30 秒后继续监听" : s.message;
            if (!info.contentEquals(currentMusic.getText())) currentMusic.setText(info);
        } else if (s.mode == MonitorService.Mode.REST) {
            note = s.remaining() + " 秒后继续监听";
        } else if (s.mode == MonitorService.Mode.INTERRUPTED) {
            note = s.message;
        } else if (s.mode == MonitorService.Mode.CONNECTING) {
            note = "请稍候";
        } else {
            long elapsed = (SystemClock.elapsedRealtime() - s.elapsedStart) / 1000L;
            note = String.format(Locale.CHINA, "%02d:%02d:%02d   ·   %s",
                    elapsed / 3600, elapsed / 60 % 60, elapsed % 60,
                    s.timed ? ListeningWindow.time(s.window.end) + " 自动结束" : "可锁屏使用");
            int hits = s.input.count();
            String status = "已计数 " + hits + " / " + s.rule.times;
            if (!status.contentEquals(count.getText())) count.setText(status);
            meter.display(s.input.level(), s.rule.thresholdDb);
        }
        if (!note.equals(displayedNote)) {
            subtitle.setText(note);
            displayedNote = note;
            if (warning != null) {
                boolean silent = alarmVolume() == 0;
                warning.setVisibility(silent ? View.VISIBLE : View.GONE);
                if (silent) warning.setText("闹钟静音中，点此调整");
            }
        }
    }
}
