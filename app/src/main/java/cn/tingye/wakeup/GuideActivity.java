package cn.tingye.wakeup;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.LinearLayout;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public final class GuideActivity extends NightActivity {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        page(getString(R.string.guide));
        topic(getString(R.string.guide_test), getString(R.string.guide_test_text));
        topic(getString(R.string.guide_trigger), getString(R.string.guide_trigger_text));
        topic(getString(R.string.guide_volume), getString(R.string.guide_volume_text));
        topic(getString(R.string.daily_schedule), getString(R.string.guide_plan_text));
        topic(getString(R.string.guide_lock), getString(R.string.guide_lock_text));
        topic(getString(R.string.guide_battery), getString(R.string.guide_battery_text));
        LinearLayout links = card();
        links.addView(row(R.drawable.ic_power, getString(R.string.app_battery), "", v ->
                settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)), line());
        divider(links, 52);
        links.addView(row(R.drawable.ic_notice, getString(R.string.notification_settings), "", v ->
                settings(Settings.ACTION_APP_NOTIFICATION_SETTINGS)), line());
        divider(links, 52);
        links.addView(row(R.drawable.ic_speaker, getString(R.string.system_sound), "", v ->
                settings(Settings.ACTION_SOUND_SETTINGS)), line());
        body.addView(links, line());
        space(body, 23);
        topic(getString(R.string.guide_stop), getString(R.string.guide_stop_text));
        topic(getString(R.string.guide_privacy), getString(R.string.guide_privacy_text));
        topic(getString(R.string.guide_sleep), getString(R.string.guide_sleep_text));
        LinearLayout about = card();
        about.addView(row(R.drawable.ic_help, getString(R.string.source_button), "", v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/AlexWangDa/TingYe")));
            } catch (ActivityNotFoundException | SecurityException unavailable) {
                toast(getString(R.string.no_browser));
            }
        }), line());
        divider(about, 52);
        about.addView(row(R.drawable.ic_shield, getString(R.string.license_button), "MIT",
                v -> notice("LICENSE.txt", R.string.license_button)), line());
        divider(about, 52);
        about.addView(row(R.drawable.ic_shield, getString(R.string.font_license), "OFL 1.1",
                v -> notice("OFL.txt", R.string.font_license)), line());
        body.addView(about, line());
        space(body, 20);
        body.addView(centered(getString(R.string.app_credit, BuildConfig.VERSION_NAME), 13, MUTED, false), line());
        space(body, 5);
        body.addView(centered("© 2026 AlexWangDa", 13, MUTED, false), line());
    }

    private void notice(String asset, int title) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                getAssets().open(asset), StandardCharsets.UTF_8))) {
            StringBuilder license = new StringBuilder();
            for (String line; (line = reader.readLine()) != null;) license.append(line).append('\n');
            dialog(getString(title), license.toString()).setPositiveButton(R.string.close, null).show();
        } catch (IOException unavailable) {
            toast(getString(R.string.notice_error));
        }
    }

    private void topic(String title, String detail) {
        android.widget.TextView name = heading(title);
        name.setTextColor(title.equals(getString(R.string.guide_sleep)) ? GOLD : ACCENT);
        body.addView(name);
        space(body, 7);
        body.addView(paragraph(detail), line());
        space(body, 20);
    }
}
