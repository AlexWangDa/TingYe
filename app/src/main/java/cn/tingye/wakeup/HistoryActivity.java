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
    private final SimpleDateFormat clock = new SimpleDateFormat("HH:mm", Locale.CHINA);
    private final SimpleDateFormat day = new SimpleDateFormat("M 月 d 日  HH:mm", Locale.CHINA);

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        history = new NightHistory(this);
        page("监听记录");
        clear = link("清空", R.drawable.ic_bin, v ->
                dialog("清空监听记录？", "将删除本机所有监听时间与触发记录，无法恢复。")
                        .setPositiveButton("清空", (d, choice) -> { history.clear(); drawHistory(); })
                        .setNegativeButton("取消", null).show());
        toolbar.addView(clear);
    }

    @Override protected void onResume() {
        super.onResume();
        drawHistory();
    }

    private void drawHistory() {
        body.removeAllViews();
        LinearLayout option = card();
        Switch save = toggle(R.drawable.ic_history, "保留最近 7 次记录", history.enabled());
        save.setOnCheckedChangeListener((v, on) -> {
            history.setEnabled(on);
            drawHistory();
        });
        option.addView(save, line());
        body.addView(option, line());
        space(body, 11);
        body.addView(paragraph("仅在手机上保留监听起止时间、触发次数和时间，以及最近一次麦克风中断时间。关闭后自动清空，不保存录音。"));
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
            TextView empty = centered(history.enabled() ? "暂无监听记录" : "已关闭记录", 18, TEXT, true);
            body.addView(empty, line());
            space(body, 12);
            body.addView(centered(history.enabled() ? "正式监听开始后，记录会显示在这里。" : "不影响声音监听与音乐唤醒。",
                    14, SUB, false), line());
        }
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            long start = item.optLong("start");
            long end = item.optLong("end");
            MonitorService.Session session = MonitorService.active();
            boolean ongoing = session != null && session.start == start;
            String status = end > 0 ? clock.format(new Date(end)) : ongoing ? "进行中" : "意外中断";
            LinearLayout card = card();
            card.setPadding(dp(17), dp(16), dp(17), dp(16));
            card.addView(heading(day.format(new Date(start)) + " – " + status), line());
            space(card, 7);
            int count = item.optInt("count");
            TextView countView = text("触发唤醒 " + count + " 次", 15, count == 0 ? SUB : GOLD, false);
            card.addView(countView, line());
            JSONArray rings = item.optJSONArray("rings");
            if (rings != null && rings.length() > 0) {
                space(card, 8);
                StringBuilder times = new StringBuilder();
                if (count > rings.length()) times.append("最近 30 次  ");
                for (int r = 0; r < rings.length(); r++) {
                    if (r != 0) times.append("   ");
                    times.append(clock.format(new Date(rings.optLong(r))));
                }
                card.addView(paragraph(times.toString()), line());
            }
            if (item.has("interruption")) {
                space(card, 7);
                card.addView(text(clock.format(new Date(item.optLong("interruption"))) + " 监听曾中断", 14, GOLD, false));
            }
            body.addView(card, line());
            space(body, 12);
        }
    }
}
