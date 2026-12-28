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

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        page("监听时段");
        ListeningWindow stored = preferences.window();
        start = saved == null ? stored.start : saved.getInt("start");
        end = saved == null ? stored.end : saved.getInt("end");
        timed = saved == null ? preferences.timed() : saved.getBoolean("timed");
    }

    @Override protected void onSaveInstanceState(Bundle saved) {
        saved.putInt("start", start);
        saved.putInt("end", end);
        saved.putBoolean("timed", timed);
        super.onSaveInstanceState(saved);
    }

    @Override protected void onResume() {
        super.onResume();
        showSettings();
    }

    private void showSettings() {
        body.removeAllViews();
        LinearLayout card = card();
        Switch toggle = toggle(R.drawable.ic_time, "每天按时段监听", timed);
        toggle.setOnCheckedChangeListener((t, on) -> {
            timed = on;
            showSettings();
        });
        card.addView(toggle, line());
        if (timed) timeControls(card);
        body.addView(card, line());
        space(body, 14);
        boolean same = timed && start == end;
        String explanation;
        boolean active = MonitorService.active() != null;
        boolean changingMode = preferences.timed() != timed && active;
        if (same) explanation = "请设置不同的开始和结束时间。";
        else if (changingMode) explanation = "切换模式会结束当前任务。保存后，请在首页重新开启。";
        else if (!timed) explanation = "手动模式下，点「开始监听」立即使用麦克风，需手动结束。白天不想监听时，建议保留定时模式。";
        else if (active) explanation = "保存后立即按新时段运行。时段外将停止响铃，关闭麦克风并待机。";
        else explanation = "保存后，回首页点「开启定时监听」。到结束时间会停铃并关闭麦克风，其余时间只保留待机通知。";
        TextView note = paragraph(explanation);
        if (same) note.setTextColor(ROSE);
        body.addView(note, line());
        space(body, 20);
        View save = button(changingMode ? "结束当前任务并保存" : "保存设置",
                R.drawable.ic_check, true, v -> save());
        save.setEnabled(!same);
        save.setAlpha(same ? .45f : 1f);
        body.addView(save, line());
        if (timed) {
            space(body, 24);
            body.addView(heading("后台运行"));
            space(body, 12);
            LinearLayout actions = card();
            if (Build.VERSION.SDK_INT >= 31) {
                actions.addView(row(R.drawable.ic_alarm, "准时启动",
                        ScheduleReceiver.precise(this) ? "已允许" : "去授权", v -> exact()), line());
                divider(actions, 52);
            }
            actions.addView(row(R.drawable.ic_power, "应用电池设置", "", v ->
                    settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)), line());
            divider(actions, 52);
            actions.addView(row(R.drawable.ic_notice, "通知设置", "", v ->
                    settings(Settings.ACTION_APP_NOTIFICATION_SETTINGS)), line());
            body.addView(actions, line());
            space(body, 12);
            if (!ScheduleReceiver.precise(this)) {
                body.addView(paragraph("未开启「闹钟和提醒」权限时，手机休眠可能导致启动延迟。可点上方「准时启动」授权。"));
                space(body, 9);
            }
            body.addView(paragraph("请允许听夜在后台运行，并将电池策略设为不限制。重启手机或服务被系统终止后，请回到首页恢复定时监听。"));
        }
    }

    private void timeControls(LinearLayout card) {
        divider(card, 16);
        if (largeFont()) {
            card.addView(row(R.drawable.ic_time, "开始时间", ListeningWindow.time(start),
                    v -> pick(true)), line());
            divider(card, 52);
            card.addView(row(R.drawable.ic_sun, "结束时间",
                    (end < start ? "次日 " : "") + ListeningWindow.time(end), v -> pick(false)), line());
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
        TextView total = centered("每日监听 " + TimeBand.length(window), 14, TEXT, false);
        total.setContentDescription("每日监听 " + window.fullLabel() + "，共 " + TimeBand.length(window));
        card.addView(total, line());
        space(card, 17);
    }

    private View timeCell(boolean beginning) {
        LinearLayout cell = vertical();
        cell.setBackground(ripple(CLEAR, 12));
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(4), dp(11), dp(4), dp(10));
        boolean tomorrow = !beginning && end < start;
        String title = beginning ? "开始时间" : "结束时间";
        int value = beginning ? start : end;
        TextView field = text(title + (tomorrow ? " · 次日" : ""), 13, beginning ? ACCENT : GOLD, false);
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
        asButton(cell, title + "，" + (tomorrow ? "次日 " : "") + ListeningWindow.time(value), v -> pick(beginning));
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
        ListeningWindow value = start == end ? preferences.window() : new ListeningWindow(start, end);
        boolean changedMode = preferences.timed() != timed;
        if (changedMode) {
            if (MonitorService.active() != null) MonitorService.command(this, MonitorService.STOP);
            ScheduleReceiver.disarm(this);
        }
        preferences.schedule(timed, value);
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
