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
    private TextView statusTitle;
    private TextView subtitle;
    private TextView count;
    private TextView warning;
    private TextView currentMusic;
    private Button first;
    private NotificationManager notifications;
    private WakeAlerts.Access access;
    private String displayedNote;
    private boolean foreground;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        notifications = getSystemService(NotificationManager.class);
        lake(true);
        LinearLayout identity = horizontal();
        identity.setMinimumHeight(dp(48));
        identity.setBackground(ripple(CLEAR, 16));
        identity.addView(brandMark(30));
        space(identity, 7);
        TextView brand = displayTitle(getString(R.string.app_name), 21);
        brand.setGravity(Gravity.START);
        decorative(brand);
        identity.addView(brand, weight());
        asButton(identity, getString(R.string.about_title), v -> open(AboutActivity.class));
        toolbar.addView(identity, weight());
        toolbar.addView(skyAction(R.drawable.ic_language, getString(R.string.change_language),
                v -> AppLanguage.show(this)));
        toolbar.addView(skyAction(R.drawable.ic_history, getString(R.string.history), v -> open(HistoryActivity.class)));
        toolbar.addView(skyAction(R.drawable.ic_help, getString(R.string.guide), v -> open(GuideActivity.class)));
    }

    @Override protected void onResume() {
        super.onResume();
        WakeAlerts.prepare(this);
        access = new WakeAlerts.Access(this);
        MonitorService.refreshControls();
        built = false;
        if ((preferences.armed() || preferences.autoOpen()) && MonitorService.active() == null) {
            ScheduleReceiver.updateReminderLanguage(this);
        }
        ui.removeCallbacks(update);
        render();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (ScheduleReceiver.RECOVER.equals(intent.getAction()) && preferences.armed()) {
            ScheduleStart.nextVisit();
        }
        // A notification tap must put the stop controls in view even after scrolling down.
        scroll.scrollTo(0, 0);
    }

    @Override protected void onPostResume() {
        super.onPostResume();
        foreground = true;
        tryAutomaticStart();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && foreground) tryAutomaticStart();
    }

    private void tryAutomaticStart() {
        if (!ScheduleStart.pending() || isFinishing() || !preferences.autoOpen()) return;
        if (MonitorService.active() != null || SystemClock.elapsedRealtime() < startingUntil) {
            ScheduleStart.handled();
            return;
        }
        // A blocked attempt stays visible and can be retried on return from settings. Never
        // request permissions, show a modal dialog or silently accept a hidden notification.
        if (ScheduleStart.locked(this) || !ScheduleStart.ready(this, new WakeAlerts.Access(this))) return;
        ScheduleStart.handled();
        start();
    }

    @Override protected void onPause() {
        foreground = false;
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
            if (mode == MonitorService.Mode.RINGING) scroll.scrollTo(0, 0);
        }
        int failure = MonitorService.takeFailure();
        if (failure != 0) {
            startingUntil = 0;
            toast(getString(failure));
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
                label(first, waiting ? getString(R.string.starting) : beginLabel(), R.drawable.ic_mic, INK);
                if (preferences.autoOpen()) {
                    statusTitle.setText(waiting ? R.string.starting : R.string.schedule_off);
                    subtitle.setText(waiting ? Labels.window(this, preferences.window()) : getString(R.string.auto_check));
                }
            }
            updateWarnings();
        }
        ui.postDelayed(update, (session == null || mode == MonitorService.Mode.WAITING)
                && startingUntil == 0 ? 750 : 150);
    }

    private void title(String title, String hint) {
        statusTitle = displayTitle(title, title.length() > (inChinese() ? 5 : 12) ? 25 : 30);
        body.addView(statusTitle, line());
        space(body, 8);
        subtitle = centered(hint, 14, SUB, false);
        body.addView(subtitle, line());
        space(body, 20);
    }

    private String beginLabel() {
        if (preferences.armed()) return getString(R.string.resume_schedule);
        return preferences.timed() ? getString(R.string.enable_schedule) : getString(R.string.start_listening);
    }

    private void idle() {
        setVolumeControlStream(AudioManager.USE_DEFAULT_STREAM_TYPE);
        if (preferences.autoOpen()) {
            int next = preferences.bootStart() ? R.string.next_open_or_boot : R.string.next_open;
            title(getString(ScheduleStart.paused() ? R.string.paused_schedule : R.string.schedule_off),
                    getString(ScheduleStart.paused() ? next : R.string.auto_check));
        } else if (preferences.armed()) title(getString(R.string.schedule_interrupted), getString(R.string.tap_to_resume));
        else title(getString(R.string.good_night), getString(R.string.home_intro));
        first = button(beginLabel(), R.drawable.ic_mic, true, v -> requestMic(true));
        first.setTag("start");
        body.addView(first, line());
        if (preferences.armed() && !preferences.autoOpen()) {
            body.addView(link(getString(R.string.cancel_schedule), 0, v -> {
                ScheduleReceiver.disarm(this);
                built = false;
                ui.removeCallbacks(update);
                render();
            }), line());
        }
        controls();
    }

    private void controls() {
        if (access.prompt() != 0) accessPrompt();
        warning = centered("", 14, GOLD, false);
        warning.setMinHeight(dp(48));
        warning.setBackground(ripple(CLEAR, 16));
        warning.setOnClickListener(v -> {
            if (alarmVolume() == 0 || dndWarning()) settings(Settings.ACTION_SOUND_SETTINGS);
            else whenIdle(ScheduleActivity.class);
        });
        body.addView(warning, line());
        updateWarnings();
        space(body, 10);
        LinearLayout settings = horizontal();
        settings.addView(heading(getString(R.string.wake_settings)), weight());
        Button test = link(getString(R.string.sound_test), R.drawable.ic_wave, v -> {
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
                : row(R.drawable.ic_time, getString(R.string.schedule), getString(R.string.manual), edit), line());
        divider(card, 52);
        card.addView(row(R.drawable.ic_tuning, getString(R.string.trigger_rules), Labels.rule(this, preferences.rule()),
                v -> whenIdle(RulesActivity.class)), line());
        divider(card, 52);
        card.addView(row(R.drawable.ic_music, getString(R.string.alarm_music), new TrackLibrary(this).selected().title(this),
                v -> whenIdle(MusicActivity.class)), line());
        if (access.prompt() == 0) {
            divider(card, 52);
            card.addView(accessRow(), line());
        }
        Vibrator vibrator = getSystemService(Vibrator.class);
        if (vibrator != null && vibrator.hasVibrator()) {
            divider(card, 52);
            Switch toggle = toggle(R.drawable.ic_vibrate, getString(R.string.also_vibrate), preferences.vibrate());
            toggle.setOnCheckedChangeListener((v, on) -> preferences.vibrate(on));
            card.addView(toggle, line());
        }
        body.addView(card, line());
        privacy();
    }

    /** Promote missing settings to a single, non-blocking prompt just below the main control. */
    private void accessPrompt() {
        space(body, 12);
        LinearLayout prompt = horizontal();
        prompt.setTag("permission-prompt");
        prompt.setPadding(dp(14), dp(10), dp(12), dp(10));
        prompt.setMinimumHeight(dp(52));
        prompt.setBackground(ripple(0xFF28283C, 14));
        prompt.addView(icon(R.drawable.ic_shield, GOLD, 20));
        space(prompt, 10);
        String message = getString(access.prompt());
        TextView issue = text(message, 14, GOLD, false);
        decorative(issue);
        prompt.addView(issue, weight());
        space(prompt, 8);
        TextView fix = text(getString(R.string.access_settings), 14, TEXT, true);
        decorative(fix);
        prompt.addView(fix);
        space(prompt, 3);
        prompt.addView(icon(R.drawable.ic_right, SUB, 16));
        asButton(prompt, getString(R.string.label_value, message, getString(R.string.access_settings)),
                v -> open(AlertSettingsActivity.class));
        body.addView(prompt, line());
    }

    private View accessRow() {
        return row(R.drawable.ic_notice, getString(R.string.access_title), getString(R.string.test_short),
                v -> open(AlertSettingsActivity.class));
    }

    /** The entire time strip opens the same editor, including both endpoints. */
    private View hours(ListeningWindow window, View.OnClickListener edit) {
        if (largeFont()) {
            String name = getString(R.string.schedule);
            if (preferences.autoOpen()) name += " · " + getString(R.string.auto_badge);
            return row(R.drawable.ic_time, name, Labels.window(this, window), edit);
        }
        LinearLayout box = vertical();
        box.setBackground(ripple(CLEAR, 14));
        box.setPadding(dp(17), dp(15), dp(13), dp(13));
        LinearLayout info = horizontal();
        info.addView(icon(R.drawable.ic_time, GOLD, 22));
        space(info, 13);
        TextView name = text(getString(R.string.schedule), 16, TEXT, false);
        decorative(name);
        info.addView(name, weight());
        TextView duration = preferences.autoOpen()
                ? text(getString(R.string.auto_badge), 13, MINT, false)
                : text(getString(R.string.daily_duration, Labels.duration(this, window)), 13, SUB, false);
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
            TextView tomorrow = text(getString(R.string.next_day), 12, SUB, false);
            tomorrow.setPadding(0, dp(6), 0, 0);
            decorative(tomorrow);
            clocks.addView(tomorrow);
            space(clocks, 6);
        }
        TextView end = clockText(window.end, size);
        decorative(end);
        clocks.addView(end);
        box.addView(clocks, line());
        String description = getString(R.string.schedule_a11y, Labels.window(this, window), Labels.duration(this, window));
        if (preferences.autoOpen()) description += " · " + getString(R.string.auto_badge);
        asButton(box, description, edit);
        return box;
    }

    private void whenIdle(Class<? extends NightActivity> next) {
        if (!MonitorService.busy() && first.isEnabled()) open(next);
    }

    private void privacy() {
        space(body, 17);
        TextView privacy = centered(getString(R.string.privacy_note), 13, MUTED, false);
        leading(privacy, R.drawable.ic_shield, MUTED, 16, 6);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(WRAP, WRAP);
        p.gravity = Gravity.CENTER_HORIZONTAL;
        body.addView(privacy, p);
    }

    private boolean dndWarning() {
        if (!preferences.autoOpen()) return false;
        int filter = notifications.getCurrentInterruptionFilter();
        return filter == NotificationManager.INTERRUPTION_FILTER_NONE
                || filter == NotificationManager.INTERRUPTION_FILTER_PRIORITY;
    }

    private void updateWarnings() {
        if (warning == null) return;
        boolean silent = alarmVolume() == 0;
        boolean dnd = dndWarning();
        boolean inexact = shown == MonitorService.Mode.WAITING && !ScheduleReceiver.precise(this);
        warning.setVisibility(silent || dnd || inexact ? View.VISIBLE : View.GONE);
        String message = getString(silent ? R.string.silent_tap : dnd ? R.string.check_dnd : R.string.late_tap);
        if (!warning.getText().toString().equals(message)) warning.setText(message);
    }

    @Override void micGranted() {
        ScheduleStart.handled();
        if (MonitorService.active() != null) return;
        if (alarmVolume() == 0) {
            dialog(getString(R.string.zero_volume), getString(R.string.increase_volume))
                    .setPositiveButton(getString(R.string.adjust_volume), (d, i) -> settings(Settings.ACTION_SOUND_SETTINGS))
                    .setNegativeButton(getString(R.string.cancel), null).show();
            return;
        }
        String caution = "";
        WakeAlerts.Access current = new WakeAlerts.Access(this);
        if (current.muted) {
            dialog(getString(R.string.access_muted), getString(R.string.access_muted_hint))
                    .setPositiveButton(R.string.check_settings, (d, i) -> open(AlertSettingsActivity.class))
                    .setNegativeButton(R.string.cancel, null).show();
            return;
        }
        boolean hidden = !current.alarms || !current.status;
        if (hidden) {
            caution = getString(R.string.check_notifications);
        }
        if (notifications.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL) {
            caution += "\n" + getString(R.string.check_dnd);
        }
        if (!caution.isEmpty()) {
            dialog(getString(R.string.check_first), caution.trim())
                    .setNegativeButton(getString(R.string.check_settings), (d, i) -> {
                        if (hidden) open(AlertSettingsActivity.class);
                        else settings(Settings.ACTION_SOUND_SETTINGS);
                    })
                    .setPositiveButton(getString(R.string.continue_listening), (d, i) -> start()).show();
        } else start();
    }

    private void start() {
        if (MonitorService.active() != null || isFinishing() || SystemClock.elapsedRealtime() < startingUntil) return;
        try {
            MonitorService.command(this, MonitorService.START);
            startingUntil = SystemClock.elapsedRealtime() + 6000;
            ui.removeCallbacks(update);
            render();
        } catch (RuntimeException restricted) {
            toast(getString(R.string.start_failed));
        }
    }

    private void monitoring(MonitorService.Session session) {
        setVolumeControlStream(AudioManager.STREAM_ALARM);
        String stop = getString(preferences.autoOpen() ? R.string.pause_schedule
                : session.timed ? R.string.disable_schedule : R.string.stop_listening);
        if (session.mode == MonitorService.Mode.WAITING) {
            title(getString(R.string.standby), getString(R.string.mic_off_until, ListeningWindow.time(session.window.start)));
            first = button(stop, R.drawable.ic_stop, false, v -> requestStop());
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
            case RINGING: headline = getString(R.string.alarm_playing); break;
            case REST: headline = getString(R.string.music_stopped); break;
            case INTERRUPTED: headline = getString(R.string.interrupted); break;
            case CONNECTING: headline = getString(R.string.connecting); break;
            default: headline = getString(R.string.listening);
        }
        title(headline, "");
        if (ringing || resting) {
            first = button(getString(ringing ? R.string.awake : R.string.resume_now), ringing ? R.drawable.ic_sun : R.drawable.ic_mic,
                    true, v -> MonitorService.command(this, ringing ? MonitorService.QUIET : MonitorService.RESUME));
            if (ringing) first.setMinHeight(dp(68));
            body.addView(first, line());
            space(body, 10);
            body.addView(button(stop, R.drawable.ic_stop, false, v -> requestStop()), line());
            space(body, 16);
            currentMusic = centered("", 14, SUB, false);
            body.addView(currentMusic, line());
            return;
        }
        first = button(stop, R.drawable.ic_stop, false, v -> requestStop());
        first.setMinHeight(dp(58));
        body.addView(first, line());
        if (access.prompt() != 0) accessPrompt();
        space(body, 22);
        if (interrupted) {
            subtitle.setTextColor(GOLD);
            body.addView(paragraph(getString(R.string.retry_advice)));
            body.addView(link(getString(R.string.open_guide), R.drawable.ic_help, v -> open(GuideActivity.class)));
        } else {
            LinearLayout live = card();
            live.setPadding(dp(18), dp(16), dp(18), dp(18));
            LinearLayout info = horizontal();
            info.addView(heading(getString(R.string.live_volume)), weight());
            count = text("", 14, MINT, true);
            info.addView(count);
            live.addView(info, line());
            space(live, 9);
            meter = new LevelView(this, session.rule);
            live.addView(meter, new LinearLayout.LayoutParams(MATCH, dp(35)));
            space(live, 8);
            TextView rule = text(getString(R.string.rule_and_count, Labels.rule(this, session.rule), session.rings),
                    14, SUB, false);
            live.addView(rule, line());
            body.addView(live, line());
        }
        if (session.timed || access.prompt() == 0) {
            space(body, 14);
            LinearLayout timer = card();
            if (session.timed) timer.addView(hours(session.window, v -> open(ScheduleActivity.class)), line());
            if (access.prompt() == 0) {
                if (session.timed) divider(timer, 52);
                timer.addView(accessRow(), line());
            }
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
            note = getString(R.string.playing_time, s.remaining());
            String info = getString(s.message == 0 ? R.string.awake_hint : s.message);
            if (!info.contentEquals(currentMusic.getText())) currentMusic.setText(info);
        } else if (s.mode == MonitorService.Mode.REST) {
            note = getString(R.string.resuming_in, s.remaining());
        } else if (s.mode == MonitorService.Mode.INTERRUPTED) {
            note = getString(s.message);
        } else if (s.mode == MonitorService.Mode.CONNECTING) {
            note = getString(R.string.please_wait);
        } else {
            long elapsed = (SystemClock.elapsedRealtime() - s.elapsedStart) / 1000L;
            note = String.format(Locale.ROOT, "%02d:%02d:%02d   ·   %s",
                    elapsed / 3600, elapsed / 60 % 60, elapsed % 60,
                    s.timed ? getString(R.string.ends_at, ListeningWindow.time(s.window.end)) : getString(R.string.safe_to_lock));
            int hits = s.input.count();
            String status = getString(R.string.counted, hits, s.rule.times);
            if (!status.contentEquals(count.getText())) count.setText(status);
            meter.display(s.input.level(), s.rule.thresholdDb);
        }
        if (!note.equals(displayedNote)) {
            subtitle.setText(note);
            displayedNote = note;
            if (warning != null) {
                boolean silent = alarmVolume() == 0;
                boolean dnd = dndWarning();
                warning.setVisibility(silent || dnd ? View.VISIBLE : View.GONE);
                if (silent || dnd) warning.setText(silent ? R.string.muted_now : R.string.check_dnd);
            }
        }
    }
}
