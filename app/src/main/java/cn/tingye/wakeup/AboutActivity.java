package cn.tingye.wakeup;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** All content is bundled locally. Only a tap on the open button leaves the app. */
public final class AboutActivity extends NightActivity {
    private static final String REPOSITORY = "https://github.com/AlexWangDa/TingYe";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        page(getString(R.string.about_title));
        LinearLayout identity = vertical();
        identity.setGravity(Gravity.CENTER_HORIZONTAL);
        space(identity, 6);
        identity.addView(brandMark(68));
        space(identity, 16);
        identity.addView(centered(getString(R.string.about_summary), 16, GOLD, true), line());
        space(identity, 10);
        TextView privacy = paragraph(getString(R.string.about_local));
        privacy.setGravity(Gravity.CENTER);
        identity.addView(privacy, line());
        body.addView(identity, line());
        space(body, 24);

        body.addView(heading(getString(R.string.project_address)), line());
        space(body, 10);
        LinearLayout project = card();
        TextView address = text(REPOSITORY, 14, TEXT, false);
        address.setTextDirection(View.TEXT_DIRECTION_LTR);
        address.setTextIsSelectable(true);
        address.setPadding(dp(16), dp(17), dp(16), dp(17));
        project.addView(address, line());
        divider(project, 16);
        Button open = link(getString(R.string.source_button), R.drawable.ic_external, v -> openRepository());
        Button copy = link(getString(R.string.copy_url), R.drawable.ic_copy, v -> copyAddress());
        LinearLayout actions = largeFont() ? vertical() : horizontal();
        actions.addView(open, largeFont() ? line() : weight());
        actions.addView(copy, largeFont() ? line() : weight());
        project.addView(actions, line());
        body.addView(project, line());
        space(body, 20);

        LinearLayout licenses = card();
        licenses.addView(row(R.drawable.ic_shield, getString(R.string.license_button), "MIT",
                v -> notice("LICENSE.txt", R.string.license_button)), line());
        divider(licenses, 52);
        licenses.addView(row(R.drawable.ic_shield, getString(R.string.font_license), "OFL 1.1",
                v -> notice("OFL.txt", R.string.font_license)), line());
        body.addView(licenses, line());
        space(body, 24);
        body.addView(centered(getString(R.string.app_credit, BuildConfig.VERSION_NAME), 13, SUB, false), line());
        space(body, 5);
        body.addView(centered("© 2026 AlexWangDa", 13, MUTED, false), line());
    }

    private void openRepository() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(REPOSITORY)));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            toast(getString(R.string.no_browser));
        }
    }

    private void copyAddress() {
        try {
            getSystemService(ClipboardManager.class).setPrimaryClip(
                    ClipData.newPlainText(getString(R.string.project_address), REPOSITORY));
            // Android 13+ provides its own visual confirmation.
            if (Build.VERSION.SDK_INT < 33) toast(getString(R.string.url_copied));
        } catch (SecurityException restricted) {
            toast(getString(R.string.copy_manually));
        }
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
}
