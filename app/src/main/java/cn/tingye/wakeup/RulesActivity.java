package cn.tingye.wakeup;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

public final class RulesActivity extends MicActivity implements Microphone.Listener {
    static final String TEST = "silentTest";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable poll = this::refresh;
    private Microphone input;
    private TextView count;
    private TextView feedback;
    private TextView meterLabel;
    private LevelView meter;
    private TextView sensitivity;
    private TextView times;
    private TextView seconds;
    private ImageButton downTime, upTime, downCount, upCount;
    private Button test;
    private SeekBar slider;
    private Rule rule;
    private boolean autoTest;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (MonitorService.busy()) {
            toast("如需更改规则，请先结束监听");
            finish();
            return;
        }
        autoTest = saved == null && getIntent().getBooleanExtra(TEST, false);
        rule = preferences.rule();
        page("触发规则");
        toolbar.addView(link("恢复默认", 0, v -> change(Rule.DEFAULT)));
        reviewPanel();
        space(body, 18);
        body.addView(heading("满足以下条件才响铃"));
        space(body, 11);
        LinearLayout controls = card();
        controls.addView(stepper("触发次数", true), line());
        divider(controls, 16);
        controls.addView(stepper("时间范围", false), line());
        divider(controls, 16);
        LinearLayout sensitivityPanel = vertical();
        sensitivityPanel.setPadding(dp(16), dp(14), dp(16), dp(15));
        LinearLayout sensitivityRow = horizontal();
        sensitivityRow.addView(text("灵敏度", 16, TEXT, false), weight());
        sensitivity = text("", 15, ACCENT, true);
        sensitivityRow.addView(sensitivity);
        sensitivityPanel.addView(sensitivityRow, line());
        slider = new SeekBar(this);
        slider.setMax(100);
        slider.setProgress(rule.sensitivity);
        slider.setPadding(dp(9), 0, dp(9), 0);
        slider.setMinimumHeight(dp(48));
        slider.setContentDescription("灵敏度，调高更容易触发");
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) change(new Rule(rule.times, rule.seconds, progress));
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { preferences.save(rule); }
        });
        sensitivityPanel.addView(slider, new LinearLayout.LayoutParams(MATCH, dp(50)));
        LinearLayout keys = horizontal();
        keys.addView(text("低 · 更难触发", 13, MUTED, false), weight());
        TextView high = text("高 · 更易触发", 13, MUTED, false);
        high.setGravity(Gravity.END);
        keys.addView(high, weight());
        sensitivityPanel.addView(keys, line());
        controls.addView(sensitivityPanel, line());
        body.addView(controls, line());
        space(body, 17);
        body.addView(paragraph("每次声响超过黄线约 0.24 秒才计数。音量降下来至少 0.4 秒后，才会计下一次。超出时间范围的次数会自动清除。"));
        space(body, 10);
        body.addView(paragraph("如果说话也被频繁计数，请降低灵敏度。若测试时很难达到黄线，请调高灵敏度。修改自动保存。"));
        showRule();
        displayTest();
    }

    @Override protected void onPostResume() {
        super.onPostResume();
        if (isFinishing()) return;
        ui.removeCallbacks(poll);
        refresh();
        if (autoTest && !isFinishing()) {
            autoTest = false;
            requestMic(false);
        }
    }

    private void reviewPanel() {
        LinearLayout panel = card();
        panel.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout head = horizontal();
        head.addView(heading("声音测试"), weight());
        count = text("", 16, ACCENT, true);
        head.addView(count);
        panel.addView(head, line());
        space(panel, 6);
        meter = new LevelView(this, rule);
        panel.addView(meter, new LinearLayout.LayoutParams(MATCH, dp(42)));
        meterLabel = text("", 13, MUTED, false);
        panel.addView(meterLabel, line());
        space(panel, 11);
        feedback = paragraph("");
        feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        panel.addView(feedback, line());
        space(panel, 13);
        test = button("开始测试", R.drawable.ic_mic, false, v -> {
            if (input != null) stopTest();
            else requestMic(false);
        });
        panel.addView(test, line());
        body.addView(panel, line());
    }

    private LinearLayout stepper(String title, boolean isCount) {
        boolean stacked = largeFont();
        LinearLayout outer = stacked ? vertical() : horizontal();
        outer.setPadding(dp(16), dp(stacked ? 12 : 6), dp(10), dp(6));
        TextView label = text(title, 16, TEXT, false);
        outer.addView(label, stacked ? line() : weight());
        LinearLayout buttons = horizontal();
        buttons.setGravity(Gravity.CENTER);
        ImageButton minus = iconButton(R.drawable.ic_minus, "减少" + title, ACCENT,
                v -> adjust(isCount, -1));
        ImageButton plus = iconButton(R.drawable.ic_plus, "增加" + title, ACCENT,
                v -> adjust(isCount, 1));
        roundButton(minus, NEST, 33);
        roundButton(plus, NEST, 33);
        TextView value = centered("", 16, TEXT, true);
        value.setMinWidth(dp(64));
        value.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        buttons.addView(minus);
        buttons.addView(value);
        buttons.addView(plus);
        outer.addView(buttons, stacked ? line() : new LinearLayout.LayoutParams(WRAP, WRAP));
        if (isCount) { downCount = minus; upCount = plus; times = value; }
        else { downTime = minus; upTime = plus; seconds = value; }
        return outer;
    }

    private void adjust(boolean count, int sign) {
        change(new Rule(rule.times + (count ? sign : 0),
                rule.seconds + (count ? 0 : sign * 5), rule.sensitivity));
    }

    private void change(Rule updated) {
        rule = updated;
        if (input != null) input.apply(rule);
        showRule();
        if (!slider.isPressed()) preferences.save(rule);
    }

    private void showRule() {
        sensitivity.setText(getString(R.string.sensitivity_value, rule.sensitivity));
        if (slider.getProgress() != rule.sensitivity) slider.setProgress(rule.sensitivity);
        times.setText(getString(R.string.repetitions, rule.times));
        seconds.setText(getString(R.string.seconds, rule.seconds));
        enabled(downCount, rule.times > Rule.MIN_COUNT);
        enabled(upCount, rule.times < Rule.MAX_COUNT);
        enabled(downTime, rule.seconds > Rule.MIN_SECONDS);
        enabled(upTime, rule.seconds < Rule.MAX_SECONDS);
        meter.display(input == null ? -100 : input.level(), rule.thresholdDb);
        meterLabel.setText(getString(R.string.threshold, rule.thresholdDb));
        if (input == null) count.setText(getString(R.string.hits, 0, rule.times));
    }

    private void enabled(View view, boolean enable) {
        view.setEnabled(enable);
        view.setAlpha(enable ? 1f : 0.35f);
    }

    @Override void micGranted() {
        if (isFinishing() || input != null || MonitorService.busy()) return;
        input = new Microphone(this, rule, true, this);
        input.start();
        displayTest();
        ui.removeCallbacks(poll);
        refresh();
    }

    private void stopTest() {
        if (input != null) {
            input.close();
            input = null;
        }
        if (test != null) displayTest();
    }

    private void displayTest() {
        if (input == null) {
            feedback.setText("把手机放在床边，间隔一秒说几声“啊”，看看计数有没有变化。测试不会响铃。");
            feedback.setTextColor(SUB);
            count.setText(getString(R.string.hits, 0, rule.times));
            count.setTextColor(ACCENT);
            meter.display(-100, rule.thresholdDb);
            label(test, "开始测试", R.drawable.ic_mic, ACCENT);
        } else {
            label(test, "停止测试", R.drawable.ic_stop, ACCENT);
        }
    }

    private void refresh() {
        if (MonitorService.busy()) {
            stopTest();
            toast("已到设定时间，正式监听已开始");
            finish();
            return;
        }
        if (input == null) {
            ui.postDelayed(poll, 500);
            return;
        }
        int hits = input.count();
        boolean met = hits >= rule.times;
        String status = getString(R.string.hits, hits, rule.times);
        if (!status.contentEquals(count.getText())) count.setText(status);
        count.setTextColor(met ? MINT : ACCENT);
        meter.display(input.level(), rule.thresholdDb);
        String message;
        int color = SUB;
        switch (input.health()) {
            case READY:
                if (met) {
                    color = MINT;
                    message = "已达到规则。正式监听时会播放音乐，本次测试不会响铃。";
                } else if (input.waitingForQuiet()) {
                    message = "已计入一次。停顿一下再发声，持续一声只算一次。";
                } else {
                    message = "正在测试，不会响铃。请分开说几声“啊”，观察计数。";
                }
                break;
            case MUTED:
            case UNAVAILABLE:
                color = GOLD;
                message = "收不到声音，请检查麦克风开关，或关闭占用麦克风的应用。";
                break;
            default: message = "正在连接麦克风…";
        }
        if (!message.contentEquals(feedback.getText())) {
            feedback.setTextColor(color);
            feedback.setText(message);
        }
        ui.postDelayed(poll, 110);
    }

    @Override public void healthChanged(Microphone source, Microphone.Health state) {
        if (source == input && state == Microphone.Health.NO_PERMISSION) {
            stopTest();
            toast("麦克风权限已关闭");
        }
    }

    @Override public void triggered(Microphone source) {
        // Test mode never calls this, and it never has a player.
    }

    @Override protected void onPause() {
        ui.removeCallbacks(poll);
        if (rule != null) preferences.save(rule);
        stopTest();
        super.onPause();
    }
}
