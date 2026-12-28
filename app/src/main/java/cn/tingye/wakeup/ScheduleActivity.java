package cn.tingye.wakeup;

import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/** Edits the local daily window. Returning without saving leaves the active window unchanged. */
public final class ScheduleActivity extends NightActivity {
    private int start;
    private int end;
    private boolean timed;
    private boolean automatic;
    private boolean bootStart;
    private boolean bootReminder;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        page(getString(R.string.schedule));
        ListeningWindow stored = preferences.window();
        start = saved == null ? stored.start : saved.getInt("start");
        end = saved == null ? stored.end : saved.getInt("end");
        timed = saved == null ? preferences.timed() : saved.getBoolean("timed");
        automatic = saved == null ? preferences.autoOpen() : saved.getBoolean("automatic");
        bootStart = saved == null ? preferences.bootStart() : saved.getBoolean("bootStart");
        bootReminder = saved == null ? preferences.bootReminder() : saved.getBoolean("bootReminder");
    }

    @Override protected void onSaveInstanceState(Bundle saved) {
        saved.putInt("start", start);
        saved.putInt("end", end);
        saved.putBoolean("timed", timed);
        saved.putBoolean("automatic", automatic);
        saved.putBoolean("bootStart", bootStart);
        saved.putBoolean("bootReminder", bootReminder);
        super.onSaveInstanceState(saved);
    }

    @Override protected void onResume() {
        super.onResume();
        showSettings();
    }

    private void showSettings() {
        body.removeAllViews();
        LinearLayout card = card();
        Switch toggle = toggle(R.drawable.ic_time, getString(R.string.daily_schedule), timed);
        toggle.setOnCheckedChangeListener((t, on) -> {
            timed = on;
            showSettings();
        });
        card.addView(toggle, line());
        if (timed) timeControls(card);
        body.addView(card, line());
        if (timed) automaticControls();
        space(body, 14);
        boolean same = timed && start == end;
        String explanation;
        boolean active = MonitorService.active() != null;
        boolean changingMode = preferences.timed() != timed && active;
        if (same) explanation = getString(R.string.different_times);
        else if (changingMode) explanation = getString(R.string.mode_changes);
        else if (!timed) explanation = getString(R.string.manual_hint);
        else if (automatic && !active && !ScheduleStart.paused()) explanation = getString(R.string.auto_save);
        else if (automatic && !active) explanation = getString(bootStart ? R.string.next_open_or_boot : R.string.next_open);
        else if (active) explanation = getString(R.string.applies_immediately);
        else explanation = getString(R.string.enable_after_save);
        TextView note = paragraph(explanation);
        if (same) note.setTextColor(ROSE);
        body.addView(note, line());
        space(body, 20);
        View save = button(getString(changingMode ? R.string.save_and_stop : R.string.save),
                R.drawable.ic_check, true, v -> save());
        save.setEnabled(!same);
        save.setAlpha(same ? .45f : 1f);
        body.addView(save, line());
        if (timed) {
            space(body, 24);
            body.addView(heading(getString(R.string.background)));
            space(body, 12);
            LinearLayout actions = card();
            if (Build.VERSION.SDK_INT >= 31) {
                actions.addView(row(R.drawable.ic_alarm, getString(R.string.exact_alarms),
                        ScheduleReceiver.precise(this) ? getString(R.string.allowed) : getString(R.string.allow), v -> exact()), line());
                divider(actions, 52);
            }
            actions.addView(row(R.drawable.ic_power, getString(R.string.battery_settings), "", v ->
                    settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)), line());
            divider(actions, 52);
            actions.addView(row(R.drawable.ic_notice, getString(R.string.access_title), "", v ->
                    open(AlertSettingsActivity.class)), line());
            body.addView(actions, line());
            space(body, 12);
            if (!ScheduleReceiver.precise(this)) {
                body.addView(paragraph(getString(R.string.exact_hint)));
                space(body, 9);
            }
            body.addView(paragraph(getString(R.string.background_hint)));
        }
    }

    private void automaticControls() {
        space(body, 14);
        LinearLayout options = card();
        Switch auto = toggle(R.drawable.ic_shield, getString(R.string.auto_open), automatic);
        auto.setOnCheckedChangeListener((button, on) -> {
            automatic = on;
            showSettings();
        });
        options.addView(auto, line());
        if (automatic) {
            divider(options, 52);
            boolean legacy = Build.VERSION.SDK_INT < 30;
            Switch boot = toggle(R.drawable.ic_power, getString(legacy ? R.string.boot_start
                    : R.string.boot_reminder), legacy ? bootStart : bootReminder);
            boot.setOnCheckedChangeListener((button, on) -> {
                if (legacy) bootStart = on;
                else bootReminder = on;
                showSettings();
            });
            options.addView(boot, line());
        }
        int message = !automatic ? R.string.auto_intro
                : Build.VERSION.SDK_INT < 30 ? R.string.boot_start_hint
                : bootReminder ? R.string.boot_reminder_hint : R.string.boot_off_hint;
        TextView hint = text(getString(message), 14, SUB, false);
        hint.setPadding(dp(17), 0, dp(17), dp(16));
        options.addView(hint, line());
        body.addView(options, line());
    }

    private void timeControls(LinearLayout card) {
        divider(card, 16);
        if (largeFont()) {
            card.addView(row(R.drawable.ic_time, getString(R.string.start_time), ListeningWindow.time(start),
                    v -> pick(true)), line());
            divider(card, 52);
            card.addView(row(R.drawable.ic_sun, getString(R.string.end_time),
                    end < start ? getString(R.string.next_time, ListeningWindow.time(end)) : ListeningWindow.time(end), v -> pick(false)), line());
        } else {
            LinearLayout clocks = horizontal();
            clocks.setPadding(dp(3), dp(6), dp(3), 0);
            clocks.addView(timeCell(true), weight());
            View middle = new View(this);
            middle.setBackgroundColor(STROKE);
            decorative(middle);
            clocks.addView(middle, new LinearLayout.LayoutParams(Math.max(1, dp(.5f)), dp(54)));
            clocks.addView(timeCell(false), weight());
            card.addView(clocks, line());
        }
        if (start == end) return;
        ListeningWindow window = new ListeningWindow(start, end);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, dp(48));
        p.setMargins(dp(12), 0, dp(12), 0);
        card.addView(new TimeBand(this, window, false), p);
        space(card, 7);
        TextView total = centered(getString(R.string.listen_duration, Labels.duration(this, window)), 14, TEXT, false);
        total.setContentDescription(getString(R.string.total_duration, Labels.window(this, window), Labels.duration(this, window)));
        card.addView(total, line());
        space(card, 17);
    }

    private View timeCell(boolean beginning) {
        LinearLayout cell = vertical();
        cell.setBackground(ripple(CLEAR, 12));
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(4), dp(11), dp(4), dp(10));
        boolean tomorrow = !beginning && end < start;
        String title = getString(beginning ? R.string.start_time : R.string.end_time);
        int value = beginning ? start : end;
        TextView field = text(tomorrow ? getString(R.string.label_next, title) : title, 13, beginning ? ACCENT : GOLD, false);
        decorative(field);
        cell.addView(field, new LinearLayout.LayoutParams(WRAP, WRAP));
        space(cell, 5);
        LinearLayout row = horizontal();
        TextView time = clockText(value, widthDp() < 355 ? 27 : 30);
        decorative(time);
        row.addView(time);
        space(row, 3);
        View edit = icon(R.drawable.ic_right, SUB, 16);
        edit.setRotation(90);
        row.addView(edit);
        cell.addView(row, new LinearLayout.LayoutParams(WRAP, WRAP));
        asButton(cell, getString(R.string.label_value, title, tomorrow
                ? getString(R.string.next_time, ListeningWindow.time(value)) : ListeningWindow.time(value)), v -> pick(beginning));
        return cell;
    }

    private void pick(boolean beginning) {
        int value = beginning ? start : end;
        new TimePickerDialog(this, (view, hour, minute) -> {
            if (beginning) start = hour * 60 + minute;
            else end = hour * 60 + minute;
            showSettings();
        }, value / 60, value % 60, true).show();
    }

    private void save() {
        if (start == end && timed) return;
        if (preferences.autoOpen() && (!automatic || !timed)) {
            dialog(getString(R.string.disable_auto_title), getString(timed
                    ? R.string.disable_auto_hint : R.string.disable_timed_hint))
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.disable_confirm, (d, i) -> applySchedule()).show();
            return;
        }
        applySchedule();
    }

    private void applySchedule() {
        ListeningWindow value = start == end ? preferences.window() : new ListeningWindow(start, end);
        boolean changedMode = preferences.timed() != timed;
        boolean newlyAutomatic = timed && automatic && !preferences.autoOpen();
        boolean turningOff = preferences.autoOpen() && (!timed || !automatic);
        if (changedMode) {
            if (MonitorService.active() != null) MonitorService.command(this, MonitorService.STOP);
            ScheduleReceiver.disarm(this);
        } else if (turningOff && MonitorService.active() == null) {
            ScheduleReceiver.disarm(this);
        }
        preferences.schedule(timed, value, automatic, bootStart, bootReminder);
        if (newlyAutomatic) ScheduleStart.nextVisit();
        if (turningOff) ScheduleStart.handled();
        if (!changedMode && timed) {
            if (!MonitorService.recheckWindow() && preferences.armed()) {
                ScheduleReceiver.schedule(this, value.now().nextChange());
            }
        }
        finish();
    }

    private void exact() {
        if (Build.VERSION.SDK_INT < 31) return;
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                    .setData(Uri.fromParts("package", getPackageName(), null)));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        }
    }
}
