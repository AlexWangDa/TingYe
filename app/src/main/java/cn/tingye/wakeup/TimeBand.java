package cn.tingye.wakeup;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

/** Two scales for the same daily window. The large scale always spans one local day. */
final class TimeBand extends View {
    private static final int DAY = 24 * 60;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float unit;
    private final ListeningWindow window;
    private final boolean compact;
    private LinearGradient light;

    TimeBand(Context context, ListeningWindow window, boolean compact) {
        super(context);
        this.window = window;
        this.compact = compact;
        unit = getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    static String length(ListeningWindow window) {
        int n = (window.end - window.start + DAY) % DAY;
        String hours = n >= 60 ? (n / 60) + " 小时" : "";
        if (n % 60 == 0) return hours;
        return hours + (hours.isEmpty() ? "" : " ") + n % 60 + " 分钟";
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        if (w > 0) light = new LinearGradient(0, 0, w, 0,
                new int[]{0xFF889FF0, 0xFFDAC7FF, NightActivity.GOLD}, null, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas c) {
        if (compact) arc(c);
        else hours(c);
    }

    private void arc(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        if (w < 14 * unit) return;
        float margin = 5 * unit;
        float base = h * .66f;
        float altitude = Math.min(h * .36f, w * .11f);
        ink.setColor(0xFF64769E);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(unit * .85f);
        path.reset();
        path.moveTo(margin, base);
        path.quadTo(w / 2f, base - 2 * altitude, w - margin, base);
        c.drawPath(path, ink);
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(NightActivity.ACCENT);
        c.drawCircle(margin, base, unit * 1.9f, ink);
        ink.setColor(NightActivity.GOLD);
        c.drawCircle(w - margin, base, unit * 1.9f, ink);
        float x = w / 2;
        float y = base - altitude;
        if (w < 46 * unit) return;
        float r = 6 * unit;
        ink.setColor(0xFF192440);
        c.drawCircle(x, y, r + unit * 2, ink);
        path.reset();
        path.moveTo(x, y - r);
        path.quadTo(x + r * .12f, y - r * .1f, x + r * .9f, y);
        path.quadTo(x + r * .12f, y + r * .1f, x, y + r);
        path.quadTo(x - r * .12f, y + r * .1f, x - r * .9f, y);
        path.quadTo(x - r * .12f, y - r * .1f, x, y - r);
        ink.setColor(NightActivity.GOLD);
        c.drawPath(path, ink);
    }

    private void hours(Canvas c) {
        int origin = window.end < window.start ? 720 : 0;
        float pad = 12 * unit;
        float width = getWidth() - 2 * pad;
        if (width <= 0) return;
        float y = 14 * unit;
        int start = (window.start - origin + DAY) % DAY;
        int end = (window.end - origin + DAY) % DAY;
        float a = pad + width * start / DAY;
        float b = pad + width * end / DAY;
        if (end == 0) b = pad + width;
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(0xFF3A4869);
        float t = 2 * unit;
        c.drawRoundRect(pad, y - t, pad + width, y + t, t, t, ink);
        ink.setShader(light);
        if (b > a) c.drawRoundRect(a, y - t, b, y + t, t, t, ink);
        else {
            c.drawRoundRect(a, y - t, pad + width, y + t, t, t, ink);
            c.drawRoundRect(pad, y - t, b, y + t, t, t, ink);
        }
        ink.setShader(null);
        ink.setTextSize(12 * unit);
        ink.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i <= 24; i++) {
            float x = pad + width * i / 24;
            ink.setColor(i % 6 == 0 ? 0xFF95A6CB : 0xFF596A8D);
            float height = (i % 6 == 0 ? 5 : 2) * unit;
            c.drawRect(x - unit / 2, y + 5 * unit, x + unit / 2, y + 5 * unit + height, ink);
            if (i % 6 == 0) {
                ink.setColor(NightActivity.SUB);
                int hour = (origin / 60 + i) % 24;
                c.drawText((hour < 10 ? "0" : "") + hour, x, y + 25 * unit, ink);
            }
        }
        ink.setColor(NightActivity.ACCENT);
        c.drawCircle(a, y, 4 * unit, ink);
        ink.setColor(NightActivity.GOLD);
        c.drawCircle(b, y, 4 * unit, ink);
    }
}
