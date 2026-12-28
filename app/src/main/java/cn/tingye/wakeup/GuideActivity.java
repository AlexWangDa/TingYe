package cn.tingye.wakeup;

import android.os.Bundle;
import android.provider.Settings;
import android.widget.LinearLayout;

public final class GuideActivity extends NightActivity {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        page(getString(R.string.guide));
        toolbar.addView(link(getString(R.string.about), 0, v -> open(AboutActivity.class)));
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
        about.addView(row(R.drawable.ic_moon, getString(R.string.about_title), BuildConfig.VERSION_NAME,
                v -> open(AboutActivity.class)), line());
        body.addView(about, line());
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
