package cn.tingye.wakeup;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

/** Local record sleeves. Each symbol is drawn on a 100-unit grid, independently of screen density. */
public final class TrackCover extends View {
    private static final int CREAM = 0xFFFFECC4;
    private static final int ICE = 0xFFE2EFFF;
    private static final int INK = 0xFF172343;
    private static final int[] DURATION_SECONDS = {
            18, 17, 16, 18, 18, 19, 16, 18, 18, 18, 15, 16, 20, 18, 21, 16
    };
    private static final int[][] COLORS = {
            {0xFF887FCA, 0xFF283D79}, {0xFFC3756A, 0xFF562A5D},
            {0xFF8065BA, 0xFF362F72}, {0xFF37939F, 0xFF1D3764},
            {0xFF5FA68A, 0xFF114448}, {0xFF41A2BF, 0xFF192C65},
            {0xFF75BFC2, 0xFF214762}, {0xFFC78CAE, 0xFF5C367C},
            {0xFFE19568, 0xFF84436F}, {0xFF789F82, 0xFF1D515E},
            {0xFF8177C8, 0xFF392B61}, {0xFF5473C4, 0xFF442968},
            {0xFFE77C49, 0xFF81314D}, {0xFF5EBEA3, 0xFF245175},
            {0xFFFFA875, 0xFF714472}, {0xFFD96065, 0xFF42386C},
            {0xFF6276AA, 0xFF364365}
    };
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path frame = new Path();
    private final Path path = new Path();
    private final String id;
    private final LinearGradient backdrop;
    private final int index;

    /** Default album artwork for Android Studio previews. */
    public TrackCover(Context context) {
        this(context, TrackLibrary.SOUNDS[0]);
    }

    TrackCover(Context context, TrackLibrary.Track track) {
        super(context);
        id = track.id;
        int i = 0;
        while (i < TrackLibrary.SOUNDS.length && !TrackLibrary.SOUNDS[i].id.equals(id)) i++;
        index = i;
        int[] colors = COLORS[i];
        backdrop = new LinearGradient(16, 0, 78, 100, colors[0], colors[1], Shader.TileMode.CLAMP);
        frame.addRoundRect(0, 0, 100, 100, 21, 21, Path.Direction.CW);
        brush.setStrokeCap(Paint.Cap.ROUND);
        brush.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    String length() {
        return index < DURATION_SECONDS.length ? "0:" + DURATION_SECONDS[index] : getContext().getString(R.string.local_file);
    }

    private void fill(int color) {
        brush.setShader(null);
        brush.setStyle(Paint.Style.FILL);
        brush.setColor(color);
    }

    private void stroke(int color, float size) {
        fill(color);
        brush.setStyle(Paint.Style.STROKE);
        brush.setStrokeWidth(size);
    }

    private void dot(Canvas c, float x, float y, float r, int color) {
        fill(color);
        c.drawCircle(x, y, r, brush);
    }

    private void line(Canvas c, float x, float y, float endX, float endY, int color, float size) {
        stroke(color, size);
        c.drawLine(x, y, endX, endY, brush);
    }

    private void star(Canvas c, float x, float y, float r) {
        fill(CREAM);
        path.reset();
        path.moveTo(x, y - r);
        path.quadTo(x + r * .15f, y - r * .12f, x + r * .82f, y);
        path.quadTo(x + r * .15f, y + r * .12f, x, y + r);
        path.quadTo(x - r * .15f, y + r * .12f, x - r * .82f, y);
        path.quadTo(x - r * .15f, y - r * .12f, x, y - r);
        c.drawPath(path, brush);
    }

    @Override protected void onDraw(Canvas c) {
        int save = c.save();
        c.scale(getWidth() / 100f, getHeight() / 100f);
        c.clipPath(frame);
        fill(0xFFFFFFFF);
        brush.setShader(backdrop);
        c.drawRect(0, 0, 100, 100, brush);
        dot(c, 18, 3, 49, 0x10FFFFFF);
        dot(c, 85, 102, 52, 0x140D143C);
        dot(c, 79, 19, 1.6f, ICE);
        dot(c, 13, 55, 1.4f, CREAM);
        dot(c, 66, 84, 1.5f, ICE);
        switch (id) {
            case "piano": keys(c); break;
            case "guitar": guitar(c); break;
            case "box": box(c); break;
            case "harp": harp(c); break;
            case "birds": birds(c); break;
            case "sea": sea(c); break;
            case "stream": stream(c); break;
            case "chimes": chime(c); break;
            case "dawn": bars(c); break;
            case "bamboo": flute(c); break;
            case "bells": bell(c); break;
            case "synth": wave(c); break;
            case "fanfare": horn(c); break;
            case "spring": blossom(c); break;
            case "horizon": ridge(c); break;
            case "cadence": drum(c); break;
            default: note(c);
        }
        c.restoreToCount(save);
    }

    private void keys(Canvas c) {
        dot(c, 64, 33, 15, 0xFFFFD29A);
        star(c, 22, 21, 6);
        star(c, 35, 12, 3);
        c.rotate(-10, 50, 57);
        fill(INK);
        c.drawRoundRect(13, 35, 87, 80, 6, 6, brush);
        for (int i = 0; i < 5; i++) {
            fill(ICE);
            c.drawRoundRect(17 + i * 13.5f, 41, 29 + i * 13.5f, 76, 2, 2, brush);
        }
        for (int i = 1; i < 5; i++) {
            if (i == 3) continue;
            line(c, 16 + i * 13.5f, 40, 16 + i * 13.5f, 58, INK, 6);
        }
    }

    private void guitar(Canvas c) {
        star(c, 27, 25, 8);
        star(c, 78, 60, 5);
        c.rotate(38, 50, 50);
        dot(c, 50, 69, 20, 0xFFFFBF77);
        dot(c, 50, 51, 15, 0xFFFFBF77);
        line(c, 50, 17, 50, 56, CREAM, 7);
        line(c, 50, 12, 50, 21, CREAM, 12);
        dot(c, 50, 58, 8, INK);
        line(c, 43, 75, 57, 75, INK, 3);
        line(c, 50, 19, 50, 74, 0xBBFFF1D6, 1.5f);
    }

    private void box(Canvas c) {
        star(c, 28, 15, 4);
        star(c, 73, 31, 6);
        star(c, 49, 36, 14);
        c.save();
        c.rotate(-24, 21, 49);
        fill(CREAM);
        c.drawRoundRect(20, 40, 79, 49, 3, 3, brush);
        c.restore();
        fill(0xFFF2AC77);
        c.drawRoundRect(20, 51, 80, 80, 5, 5, brush);
        line(c, 22, 56, 78, 56, CREAM, 5);
        line(c, 24, 78, 76, 78, CREAM, 4);
        dot(c, 50, 65, 5, INK);
    }

    private void harp(Canvas c) {
        star(c, 56, 15, 7);
        star(c, 82, 43, 4);
        for (int i = 0; i < 5; i++) {
            float x = 32 + 7.2f * i;
            line(c, x, 34 - i * 1.8f, x, 73 - i * 6.5f, ICE, 2.3f);
        }
        path.reset();
        path.moveTo(24, 30);
        path.cubicTo(39, 45, 61, 12, 74, 25);
        path.cubicTo(74, 43, 54, 68, 39, 77);
        path.lineTo(28, 77);
        path.close();
        stroke(CREAM, 6);
        c.drawPath(path, brush);
        line(c, 25, 79, 51, 79, CREAM, 5);
    }

    private void birds(Canvas c) {
        star(c, 24, 20, 5);
        line(c, 3, 85, 98, 61, 0xFFA8E2BD, 4);
        line(c, 66, 69, 81, 82, 0xFFA8E2BD, 3);
        path.reset();
        path.moveTo(12, 35);
        path.quadTo(33, 49, 47, 42);
        path.cubicTo(53, 19, 74, 20, 77, 33);
        path.lineTo(90, 37);
        path.lineTo(77, 41);
        path.cubicTo(66, 86, 28, 72, 12, 35);
        fill(CREAM);
        c.drawPath(path, brush);
        dot(c, 68, 33, 3, INK);
        fill(0xFFFFB96D);
        c.drawOval(34, 45, 58, 60, brush);
    }

    private void sea(Canvas c) {
        dot(c, 66, 31, 14, CREAM);
        star(c, 25, 22, 6);
        for (int i = 0; i < 3; i++) {
            float y = 51 + i * 16;
            float x = i % 2 == 0 ? -3 : -18;
            path.reset();
            path.moveTo(x, y);
            for (int j = 0; j < 3; j++)
                path.rCubicTo(16, -19, 34, 19, 50, 0);
            stroke(i == 0 ? ICE : 0xFFA5E5EC, 4.5f);
            c.drawPath(path, brush);
        }
    }

    private void stream(Canvas c) {
        dot(c, 71, 24, 12, CREAM);
        path.reset();
        path.moveTo(-3, 63); path.lineTo(32, 19); path.lineTo(56, 48);
        path.lineTo(69, 38); path.lineTo(105, 68); path.lineTo(100, 100);
        path.lineTo(0, 100); path.close();
        fill(0xFF275165);
        c.drawPath(path, brush);
        path.reset();
        path.moveTo(57, 49);
        path.cubicTo(11, 71, 94, 53, 54, 93);
        path.lineTo(26, 103);
        path.cubicTo(97, 61, 2, 75, 57, 49);
        fill(0xFFD8F9EF);
        c.drawPath(path, brush);
    }

    private void chime(Canvas c) {
        star(c, 81, 58, 6);
        star(c, 24, 73, 4);
        line(c, 50, 0, 50, 63, ICE, 3);
        fill(0xFFFBD8CF);
        c.drawArc(23, 19, 77, 72, -180, 180, true, brush);
        line(c, 23, 46, 77, 46, CREAM, 4);
        dot(c, 50, 54, 4, CREAM);
        c.rotate(-15, 50, 63);
        fill(ICE);
        c.drawRoundRect(44, 62, 56, 89, 2, 2, brush);
    }

    private void bars(Canvas c) {
        star(c, 76, 17, 6);
        c.rotate(-10, 50, 50);
        line(c, 14, 40, 86, 45, INK, 6);
        line(c, 14, 66, 86, 61, INK, 6);
        for (int i = 0; i < 5; i++) {
            line(c, 22 + i * 14, 29 + i * 3, 22 + i * 14, 78 - i * 3, i % 2 == 0 ? CREAM : 0xFFFFBB89, 10);
        }
    }

    private void flute(Canvas c) {
        star(c, 25, 27, 7);
        star(c, 71, 74, 6);
        c.rotate(-40, 50, 50);
        line(c, 11, 50, 87, 50, CREAM, 15);
        for (int i = 0; i < 5; i++) dot(c, 27 + 11 * i, 50, 3, INK);
        line(c, 15, 43, 15, 57, 0xFFE7945C, 4);
        line(c, 83, 43, 83, 57, 0xFFE7945C, 4);
    }

    private void bell(Canvas c) {
        star(c, 75, 19, 8);
        star(c, 22, 34, 5);
        dot(c, 50, 73, 8, CREAM);
        dot(c, 50, 25, 7, CREAM);
        path.reset();
        path.moveTo(19, 70);
        path.cubicTo(35, 55, 18, 26, 50, 26);
        path.cubicTo(82, 26, 65, 55, 81, 70);
        path.close();
        fill(ICE);
        c.drawPath(path, brush);
        line(c, 18, 70, 82, 70, CREAM, 5);
        line(c, 43, 38, 39, 52, 0xFF9AA7DE, 4);
    }

    private void wave(Canvas c) {
        star(c, 82, 20, 6);
        for (int i = 0; i < 7; i++) {
            float height = 8 + (3 - Math.abs(i - 3)) * 7;
            if (i == 2 || i == 5) height -= 10;
            line(c, 17 + i * 11, 50 - height, 17 + i * 11, 50 + height,
                    i < 3 ? 0xFFABBFFF : 0xFFFFC9C6, 6);
        }
    }

    private void horn(Canvas c) {
        star(c, 22, 24, 7);
        star(c, 83, 72, 5);
        c.rotate(-22, 50, 50);
        stroke(CREAM, 5);
        c.drawRoundRect(24, 49, 61, 68, 10, 10, brush);
        for (int i = 0; i < 3; i++) {
            line(c, 36 + i * 8, 35, 36 + i * 8, 59, 0xFFFFCC73, 4);
        }
        line(c, 13, 47, 60, 47, CREAM, 7);
        line(c, 13, 42, 13, 52, CREAM, 4);
        path.reset();
        path.moveTo(50, 43);
        path.quadTo(70, 42, 79, 24);
        path.lineTo(79, 70);
        path.quadTo(70, 52, 50, 51);
        fill(0xFFFFC658);
        c.drawPath(path, brush);
        line(c, 79, 25, 79, 69, CREAM, 5);
    }

    private void blossom(Canvas c) {
        star(c, 77, 22, 6);
        star(c, 23, 71, 5);
        line(c, 45, 52, 72, 89, 0xFFE3F6C9, 4);
        path.reset();
        path.moveTo(61, 73);
        path.quadTo(64, 49, 87, 54);
        path.quadTo(82, 72, 61, 73);
        fill(0xFFA8E6BE);
        c.drawPath(path, brush);
        for (int i = 0; i < 5; i++) {
            fill(i % 2 == 0 ? 0xFFFFD9D1 : 0xFFFFB4B7);
            c.drawOval(32, 12, 56, 47, brush);
            c.rotate(72, 44, 41);
        }
        dot(c, 44, 41, 9, 0xFFFFBB3D);
        dot(c, 42, 39, 4, CREAM);
    }

    private void ridge(Canvas c) {
        dot(c, 64, 34, 22, 0x35FFF7B0);
        dot(c, 64, 34, 16, CREAM);
        line(c, 12, 28, 31, 28, CREAM, 3);
        line(c, 22, 21, 38, 21, CREAM, 2);
        path.reset();
        path.moveTo(-4, 76); path.lineTo(31, 35); path.lineTo(52, 56);
        path.lineTo(77, 42); path.lineTo(105, 58); path.lineTo(105, 105);
        path.lineTo(-4, 105); path.close();
        fill(0xFF67416D);
        c.drawPath(path, brush);
        path.reset();
        path.moveTo(-4, 63);
        path.cubicTo(40, 51, 62, 96, 106, 57);
        path.lineTo(106, 105); path.lineTo(-4, 105); path.close();
        fill(0xFF302B57);
        c.drawPath(path, brush);
        path.reset();
        path.moveTo(55, 73);
        path.cubicTo(17, 82, 71, 87, 35, 107);
        stroke(0xFFFFCAA3, 5);
        c.drawPath(path, brush);
    }

    private void drum(Canvas c) {
        star(c, 49, 14, 5);
        fill(0xFFE35951);
        c.drawRoundRect(19, 44, 81, 79, 7, 7, brush);
        for (int i = 0; i < 3; i++) {
            line(c, 20 + i * 20, 51, 30 + i * 20, 75, CREAM, 3);
            line(c, 30 + i * 20, 75, 40 + i * 20, 51, CREAM, 3);
        }
        line(c, 20, 78, 80, 78, 0xFFFFC466, 6);
        fill(0xFFFFC466);
        c.drawOval(16, 34, 84, 55, brush);
        fill(ICE);
        c.drawOval(18, 34, 82, 50, brush);
        line(c, 15, 15, 41, 41, CREAM, 4);
        line(c, 86, 15, 58, 38, CREAM, 4);
        dot(c, 41, 41, 5, INK);
        dot(c, 58, 38, 5, INK);
    }

    private void note(Canvas c) {
        star(c, 19, 24, 7);
        line(c, 38, 32, 38, 73, ICE, 5);
        line(c, 74, 24, 74, 64, ICE, 5);
        line(c, 38, 32, 74, 24, ICE, 9);
        fill(CREAM);
        c.drawOval(17, 62, 40, 80, brush);
        c.drawOval(53, 53, 76, 71, brush);
    }
}
