package cn.tingye.wakeup;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;

/** Requests only in response to an explicit foreground tap. */
abstract class MicActivity extends NightActivity {
    private static final int REQUEST = 41;
    private boolean pending;
    private boolean resumed;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (saved != null) pending = saved.getBoolean("pendingAction");
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("pendingAction", pending);
        super.onSaveInstanceState(state);
    }

    void requestMic(boolean notifications) {
        boolean needMic = !permitted();
        boolean needNotice = notifications && Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !preferences.store.getBoolean("askedNotice", false);
        if (needMic) preferences.store.edit().putBoolean("askedMic", true).apply();
        if (needNotice) preferences.store.edit().putBoolean("askedNotice", true).apply();
        if (needMic && needNotice) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS}, REQUEST);
        } else if (needMic) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST);
        } else if (needNotice) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST);
        } else {
            pending = true;
            dispatch();
        }
    }

    boolean permitted() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code != REQUEST || grants.length == 0) return;
        if (!permitted()) {
            dialog(getString(R.string.mic_needed), getString(R.string.mic_explanation))
                    .setPositiveButton(getString(R.string.app_settings), (d, i) -> settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS))
                    .setNegativeButton(getString(R.string.cancel), null).show();
            return;
        }
        pending = true;
        dispatch();
    }

    @Override protected void onPostResume() {
        super.onPostResume();
        resumed = true;
        dispatch();
    }

    @Override protected void onPause() {
        resumed = false;
        super.onPause();
    }

    private void dispatch() {
        if (pending && resumed && !isFinishing() && permitted()) {
            pending = false;
            micGranted();
        }
    }

    abstract void micGranted();
}
