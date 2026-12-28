package cn.tingye.wakeup;

import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;

/** Minimal lock-screen controls, available only during a real alarm with user opt-in. */
public final class AlarmActivity extends NightActivity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::display;
    private TextView remaining;
    private TextView detail;

    @SuppressWarnings("deprecation")
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        MonitorService.Session session = MonitorService.active();
        if (session == null || session.mode != MonitorService.Mode.RINGING) {
            finish();
            return;
        }
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setVolumeControlStream(AudioManager.STREAM_ALARM);
        lake(false);
        body.addView(displayTitle(getString(R.string.alarm_playing), 30), line());
        space(body, 12);
        remaining = centered("", 15, SUB, false);
        body.addView(remaining, line());
        space(body, 26);
        Button awake = button(getString(R.string.awake), R.drawable.ic_sun, true, v -> stop(MonitorService.QUIET));
        awake.setMinHeight(dp(70));
        body.addView(awake, line());
        space(body, 14);
        int stop = preferences.autoOpen() ? R.string.pause_schedule
                : session.timed ? R.string.disable_schedule : R.string.stop_listening;
        body.addView(button(getString(stop), R.drawable.ic_stop, false, v -> {
            if (preferences.autoOpen()) requestStop();
            else stop(MonitorService.STOP);
        }), line());
        space(body, 18);
        detail = centered("", 14, SUB, false);
        body.addView(detail, line());
        space(body, 10);
        body.addView(link(getString(R.string.open_home), R.drawable.ic_moon, v -> {
            startActivity(WakeAlerts.home(this));
            finish();
        }), line());
    }

    private void display() {
        MonitorService.Session session = MonitorService.active();
        if (session == null || session.mode != MonitorService.Mode.RINGING || remaining == null) {
            finish();
            return;
        }
        remaining.setText(getString(R.string.time_left, session.remaining()));
        detail.setText(getString(session.message == 0 ? R.string.awake_hint : session.message));
        ui.postDelayed(tick, 500);
    }

    private void stop(String action) {
        MonitorService.command(this, action);
        finish();
    }

    @Override protected void onResume() {
        super.onResume();
        display();
    }

    @Override protected void onPause() {
        ui.removeCallbacks(tick);
        super.onPause();
    }
}
