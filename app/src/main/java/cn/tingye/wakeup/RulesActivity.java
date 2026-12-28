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
            toast(getString(R.string.stop_to_edit));
            finish();
            return;
        }
        autoTest = saved == null && getIntent().getBooleanExtra(TEST, false);
        rule = preferences.rule();
        page(getString(R.string.trigger_rules));
        toolbar.addView(link(getString(R.string.reset), 0, v -> change(Rule.DEFAULT)));
        reviewPanel();
        space(body, 18);
        body.addView(heading(getString(R.string.rule_heading)));
        space(body, 11);
        LinearLayout controls = card();
        controls.addView(stepper(getString(R.string.trigger_count), true), line());
        divider(controls, 16);
        controls.addView(stepper(getString(R.string.trigger_window), false), line());
        divider(controls, 16);
        LinearLayout sensitivityPanel = vertical();
        sensitivityPanel.setPadding(dp(16), dp(14), dp(16), dp(15));
        LinearLayout sensitivityRow = horizontal();
        sensitivityRow.addView(text(getString(R.string.sensitivity), 16, TEXT, false), weight());
        sensitivity = text("", 15, ACCENT, true);
        sensitivityRow.addView(sensitivity);
        sensitivityPanel.addView(sensitivityRow, line());
        slider = new SeekBar(this);
        slider.setMax(100);
        slider.setProgress(rule.sensitivity);
        slider.setPadding(dp(9), 0, dp(9), 0);
        slider.setMinimumHeight(dp(48));
        slider.setContentDescription(getString(R.string.sensitivity_access));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) change(new Rule(rule.times, rule.seconds, progress));
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { preferences.save(rule); }
        });
        sensitivityPanel.addView(slider, new LinearLayout.LayoutParams(MATCH, dp(50)));
        LinearLayout keys = horizontal();
        keys.addView(text(getString(R.string.less_sensitive), 13, MUTED, false), weight());
        TextView high = text(getString(R.string.more_sensitive), 13, MUTED, false);
        high.setGravity(Gravity.END);
        keys.addView(high, weight());
        sensitivityPanel.addView(keys, line());
        controls.addView(sensitivityPanel, line());
        body.addView(controls, line());
        space(body, 17);
        body.addView(paragraph(getString(R.string.counting_hint)));
        space(body, 10);
        body.addView(paragraph(getString(R.string.adjust_hint)));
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
        head.addView(heading(getString(R.string.sound_test)), weight());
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
        test = button(getString(R.string.start_test), R.drawable.ic_mic, false, v -> {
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
        ImageButton minus = iconButton(R.drawable.ic_minus, getString(R.string.decrease_setting, title), ACCENT,
                v -> adjust(isCount, -1));
        ImageButton plus = iconButton(R.drawable.ic_plus, getString(R.string.increase_setting, title), ACCENT,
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
        times.setText(getResources().getQuantityString(R.plurals.repetitions, rule.times, rule.times));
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
            feedback.setText(getString(R.string.test_explanation));
            feedback.setTextColor(SUB);
            count.setText(getString(R.string.hits, 0, rule.times));
            count.setTextColor(ACCENT);
            meter.display(-100, rule.thresholdDb);
            label(test, getString(R.string.start_test), R.drawable.ic_mic, ACCENT);
        } else {
            label(test, getString(R.string.stop_test), R.drawable.ic_stop, ACCENT);
        }
    }

    private void refresh() {
        if (MonitorService.busy()) {
            stopTest();
            toast(getString(R.string.schedule_started));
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
                    message = getString(R.string.test_success);
                } else if (input.waitingForQuiet()) {
                    message = getString(R.string.test_one);
                } else {
                    message = getString(R.string.test_in_progress);
                }
                break;
            case MUTED:
            case UNAVAILABLE:
                color = GOLD;
                message = getString(R.string.test_unavailable);
                break;
            default: message = getString(R.string.test_connecting);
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
            toast(getString(R.string.mic_disabled));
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
