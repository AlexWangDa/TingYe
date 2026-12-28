package cn.tingye.wakeup;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** A segmented dBFS meter. The triangle is the trigger threshold, never fake activity. */
final class LevelView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path marker = new Path();
    private final float unit;
    private int threshold;
    private int level = -100;

    public LevelView(Context context) {
        this(context, Rule.DEFAULT);
    }

    LevelView(Context context, Rule rule) {
        super(context);
        unit = getResources().getDisplayMetrics().density;
        threshold = rule.thresholdDb;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void display(double db, int limit) {
        int rounded = (int) Math.round(db);
        if (level == rounded && threshold == limit) return;
        level = rounded;
        threshold = limit;
        invalidate();
    }

    private float position(int db) { return Math.max(0, Math.min(1, (db + 65f) / 65f)); }

    @Override protected void onDraw(Canvas c) {
        int bars = Math.max(20, (int) (getWidth() / unit / 7));
        float step = getWidth() / (float) bars;
        float radius = step * .28f;
        float mid = getHeight() * .6f;
        float height = getHeight() * .25f;
        float limit = position(threshold);
        int active = Math.round(position(level) * bars);
        for (int i = 0; i < bars; i++) {
            float x = step * (i + .5f);
            boolean over = x >= getWidth() * limit;
            paint.setColor(i < active ? (over ? NightActivity.GOLD : NightActivity.MINT)
                    : (over ? 0xFF62536A : 0xFF3F4D70));
            c.drawRoundRect(x - radius, mid - height, x + radius, mid + height, radius, radius, paint);
        }
        float x = limit * getWidth();
        marker.reset();
        marker.moveTo(x - 4 * unit, unit);
        marker.lineTo(x + 4 * unit, unit);
        marker.lineTo(x, 6 * unit);
        marker.close();
        paint.setColor(NightActivity.GOLD);
        c.drawPath(marker, paint);
        c.drawRoundRect(x - .7f * unit, 8 * unit, x + .7f * unit, mid + height + 3 * unit, unit, unit, paint);
    }
}
