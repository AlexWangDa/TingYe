package cn.tingye.wakeup;

import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class HistoryActivity extends NightActivity {
    private NightHistory history;
    private Button clear;
    private final SimpleDateFormat clock = new SimpleDateFormat("HH:mm", Locale.ROOT);
    private SimpleDateFormat day;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        day = new SimpleDateFormat(getString(R.string.history_date), inChinese() ? Locale.CHINA : Locale.US);
        history = new NightHistory(this);
        page(getString(R.string.history));
        clear = link(getString(R.string.clear), R.drawable.ic_bin, v ->
                dialog(getString(R.string.clear_history_question), getString(R.string.clear_history_detail))
                        .setPositiveButton(getString(R.string.clear), (d, choice) -> { history.clear(); drawHistory(); })
                        .setNegativeButton(getString(R.string.cancel), null).show());
        toolbar.addView(clear);
    }

    @Override protected void onResume() {
        super.onResume();
        drawHistory();
    }

    private void drawHistory() {
        body.removeAllViews();
        LinearLayout option = card();
        Switch save = toggle(R.drawable.ic_history, getString(R.string.keep_history), history.enabled());
        save.setOnCheckedChangeListener((v, on) -> {
            history.setEnabled(on);
            drawHistory();
        });
        option.addView(save, line());
        body.addView(option, line());
        space(body, 11);
        body.addView(paragraph(getString(R.string.history_privacy)));
        space(body, 22);
        JSONArray items = history.all();
        clear.setVisibility(items.length() > 0 ? View.VISIBLE : View.GONE);
        if (items.length() == 0) {
            space(body, 38);
            LinearLayout mark = horizontal();
            mark.setGravity(android.view.Gravity.CENTER);
            mark.addView(brandMark(60));
            body.addView(mark, new LinearLayout.LayoutParams(MATCH, dp(80)));
            space(body, 14);
            TextView empty = centered(history.enabled() ? getString(R.string.history_empty) : getString(R.string.history_disabled), 18, TEXT, true);
            body.addView(empty, line());
            space(body, 12);
            body.addView(centered(history.enabled() ? getString(R.string.history_appears) : getString(R.string.history_disable_hint),
                    14, SUB, false), line());
        }
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            long start = item.optLong("start");
            long end = item.optLong("end");
            MonitorService.Session session = MonitorService.active();
            boolean ongoing = session != null && session.start == start;
            String status = end > 0 ? clock.format(new Date(end)) : getString(ongoing ? R.string.in_progress : R.string.unexpected_end);
            LinearLayout card = card();
            card.setPadding(dp(17), dp(16), dp(17), dp(16));
            card.addView(heading(day.format(new Date(start)) + " – " + status), line());
            space(card, 7);
            int count = item.optInt("count");
            TextView countView = text(getString(R.string.alarms_count, count), 15, count == 0 ? SUB : GOLD, false);
            card.addView(countView, line());
            JSONArray rings = item.optJSONArray("rings");
            if (rings != null && rings.length() > 0) {
                space(card, 8);
                StringBuilder times = new StringBuilder();
                if (count > rings.length()) times.append(getString(R.string.last_thirty)).append("  ");
                for (int r = 0; r < rings.length(); r++) {
                    if (r != 0) times.append("   ");
                    times.append(clock.format(new Date(rings.optLong(r))));
                }
                card.addView(paragraph(times.toString()), line());
            }
            if (item.has("interruption")) {
                space(card, 7);
                card.addView(text(getString(R.string.interruption_at, clock.format(new Date(item.optLong("interruption")))), 14, GOLD, false));
            }
            body.addView(card, line());
            space(body, 12);
        }
    }
}
