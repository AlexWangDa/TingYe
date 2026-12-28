package cn.tingye.wakeup;

import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import android.widget.Button;

/** Private confirmation shared by home, the lock screen and both real notifications. */
public final class PauseActivity extends NightActivity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private MonitorService.Session target;
    private Boolean ringing;

    @SuppressWarnings("deprecation")
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        target = MonitorService.active();
        if (!valid()) {
            finish();
            return;
        }
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        lake(false);
    }

    private boolean valid() {
        return target != null && target == MonitorService.active() && target.timed && preferences.autoOpen();
    }

    private void refresh() {
        if (!valid()) {
            finish();
            return;
        }
        boolean playing = target.mode == MonitorService.Mode.RINGING;
        if (ringing == null || playing != ringing) {
            ringing = playing;
            body.removeAllViews();
            body.addView(displayTitle(getString(R.string.pause_question), 26), line());
            space(body, 14);
            body.addView(centered(getString(preferences.bootStart() ? R.string.pause_boot_detail
                    : R.string.pause_detail), 16, SUB, false), line());
            space(body, 24);
            if (playing) {
                Button quiet = button(getString(R.string.awake), R.drawable.ic_sun, true, v -> {
                    if (valid()) MonitorService.command(this, MonitorService.QUIET);
                    finish();
                });
                quiet.setMinHeight(dp(68));
                body.addView(quiet, line());
                space(body, 12);
            }
            body.addView(button(getString(R.string.keep_schedule), R.drawable.ic_check, !playing,
                    v -> finish()), line());
            space(body, 12);
            body.addView(button(getString(R.string.pause_confirm), R.drawable.ic_stop, false, v -> {
                if (valid()) {
                    ScheduleStart.pause();
                    MonitorService.command(this, MonitorService.STOP);
                }
                finish();
            }), line());
        }
        ui.postDelayed(this::refresh, 500);
    }

    @Override protected void onResume() {
        super.onResume();
        if (!isFinishing()) refresh();
    }

    @Override protected void onPause() {
        ui.removeCallbacksAndMessages(null);
        super.onPause();
    }
}
