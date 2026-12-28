package cn.tingye.wakeup;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.style.ImageSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Native controls and shared night palette. All screens support scrolling and font scaling. */
@SuppressWarnings("deprecation")
abstract class NightActivity extends Activity {
    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    static final int BG = 0xFF0C1224;
    static final int PANEL = 0xFF171F38;
    static final int NEST = 0xFF263556;
    static final int STROKE = 0xFF303C5C;
    static final int TEXT = 0xFFF4F6FF;
    static final int SUB = 0xFFBEC9E5;
    static final int MUTED = 0xFF9FACCD;
    static final int ACCENT = 0xFFB5C8FF;
    static final int GOLD = 0xFFFFD7A4;
    static final int LILAC = 0xFFD0BCFF;
    static final int MINT = 0xFF8EE1CC;
    static final int ROSE = 0xFFFFB8B2;
    static final int INK = 0xFF122040;
    static final int CLEAR = Color.TRANSPARENT;

    Preferences preferences;
    AudioManager audio;
    ScrollView scroll;
    LinearLayout column;
    LinearLayout body;
    LinearLayout toolbar;
    int gutter;
    private View topSpace;
    private static Typeface titleFace;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppLanguage.localized(base));
    }

    boolean inChinese() {
        return "zh".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
    }

    @Override protected void onStart() {
        super.onStart();
        ScheduleStart.enteredPage();
    }

    @Override protected void onStop() {
        ScheduleStart.leftPage(this);
        super.onStop();
    }

    void requestStop() {
        if (preferences.autoOpen()) {
            startActivity(new Intent(this, PauseActivity.class));
        } else {
            MonitorService.command(this, MonitorService.STOP);
        }
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        preferences = new Preferences(this);
        audio = getSystemService(AudioManager.class);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            getWindow().setNavigationBarContrastEnforced(false);
        }
        gutter = widthDp() < 350 ? 16 : (widthDp() < 400 ? 20 : 24);
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        column = new LinearLayout(this) {
            @Override protected void onMeasure(int w, int h) {
                int max = dp(560);
                if (MeasureSpec.getSize(w) > max) w = MeasureSpec.makeMeasureSpec(max, MeasureSpec.EXACTLY);
                super.onMeasure(w, h);
            }
        };
        column.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(column, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            int l, r, t, b;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                l = safe.left; t = safe.top; r = safe.right; b = safe.bottom;
            } else {
                l = insets.getSystemWindowInsetLeft();
                t = insets.getSystemWindowInsetTop();
                r = insets.getSystemWindowInsetRight();
                b = insets.getSystemWindowInsetBottom();
            }
            view.setPadding(l, 0, r, b);
            if (topSpace != null && topSpace.getLayoutParams().height != t) {
                topSpace.getLayoutParams().height = t;
                topSpace.requestLayout();
            }
            return insets;
        });
    }

    void page(String title) {
        topSpace = space(column, 24);
        toolbar = horizontal();
        toolbar.setPadding(dp(Math.max(4, gutter - 12)), dp(6), dp(gutter-6), dp(6));
        toolbar.addView(iconButton(R.drawable.ic_back, getString(R.string.back), TEXT, v -> finish()));
        TextView heading = text(title, 21, TEXT, true);
        heading.setLetterSpacing(.025f);
        heading.setPadding(dp(5), dp(4), 0, dp(4));
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        toolbar.addView(heading, weight());
        column.addView(toolbar, line());
        body = vertical();
        body.setPadding(dp(gutter), dp(10), dp(gutter), dp(30));
        column.addView(body, line());
    }

    /** Edge-to-edge landscape with the toolbar above it and a fade into the canvas. */
    void lake(boolean withToolbar) {
        FrameLayout scene = new FrameLayout(this);
        int width = Math.min(560, widthDp());
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        int sceneHeight = Math.round(width * .75f);
        if (landscape) sceneHeight = 198;
        else if (getResources().getConfiguration().screenHeightDp < 705) sceneHeight -= 22;
        sceneHeight = Math.max(205, Math.min(338, sceneHeight));
        ImageView illustration = new ImageView(this);
        illustration.setImageResource(R.drawable.lake);
        illustration.setScaleType(ImageView.ScaleType.CENTER_CROP);
        decorative(illustration);
        scene.addView(illustration, new FrameLayout.LayoutParams(MATCH, MATCH));
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x000C1224, 0x410C1224, 0xBD0C1224, 0xF20C1224, BG}));
        scene.addView(shade, new FrameLayout.LayoutParams(MATCH, dp(sceneHeight * .38f), Gravity.BOTTOM));
        LinearLayout roof = vertical();
        topSpace = space(roof, 24);
        toolbar = horizontal();
        toolbar.setPadding(dp(gutter), dp(4), dp(Math.max(4, gutter - 7)), 0);
        if (withToolbar) {
            roof.addView(toolbar, line());
            scene.addView(roof, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP));
        }
        column.addView(scene, new LinearLayout.LayoutParams(MATCH, dp(sceneHeight)));
        body = vertical();
        body.setPadding(dp(gutter), 0, dp(gutter), dp(22));
        LinearLayout.LayoutParams layout = line();
        layout.topMargin = -dp(Math.min(71, sceneHeight * .248f));
        column.addView(body, layout);
    }

    int widthDp() { return getResources().getConfiguration().screenWidthDp; }

    boolean largeFont() {
        return getResources().getConfiguration().fontScale > 1.24f || widthDp() < 335;
    }

    int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    LinearLayout vertical() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    LinearLayout horizontal() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    LinearLayout.LayoutParams line() { return new LinearLayout.LayoutParams(MATCH, WRAP); }
    LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, WRAP, 1); }
    LinearLayout.LayoutParams square(int side) {
        return new LinearLayout.LayoutParams(dp(side), dp(side));
    }

    View space(LinearLayout parent, int size) {
        View v = new View(this);
        decorative(v);
        parent.addView(v, new LinearLayout.LayoutParams(dp(size), dp(size)));
        return v;
    }

    void decorative(View v) { v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); }

    GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    RippleDrawable ripple(int color, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(color == ACCENT || color == GOLD ?
                0x30132047 : 0x30BECFFF), rounded(color, radius), rounded(Color.WHITE, radius));
    }

    LinearLayout card() {
        LinearLayout c = vertical();
        GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF1A2541, PANEL});
        fill.setCornerRadius(dp(16));
        fill.setStroke(Math.max(1, dp(.5f)), 0xFF2C3959);
        c.setBackground(fill);
        c.setClipToOutline(true);
        return c;
    }

    void divider(LinearLayout parent, int start) {
        View divider = new View(this);
        decorative(divider);
        divider.setBackgroundColor(STROKE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, Math.max(1, dp(.5f)));
        p.setMargins(dp(start), 0, dp(16), 0);
        parent.addView(divider, p);
    }

    TextView text(String label, float size, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(label);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        v.setTextColor(color);
        v.setIncludeFontPadding(false);
        v.setLineSpacing(dp(2), 1.02f);
        v.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return v;
    }

    TextView centered(String label, int size, int color, boolean bold) {
        TextView v = text(label, size, color, bold);
        v.setGravity(Gravity.CENTER);
        if (Build.VERSION.SDK_INT >= 29) {
            v.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED);
        }
        return v;
    }

    TextView displayTitle(String label, int size) {
        TextView v = centered(label, size, 0xFFFFF6E8, false);
        if (inChinese()) {
            if (titleFace == null) {
                titleFace = Typeface.createFromAsset(getAssets(), "NotoSerifSC-SemiBold.ttf");
            }
            v.setTypeface(titleFace);
            v.setLetterSpacing(.075f);
        } else {
            v.setTypeface(Typeface.SERIF, Typeface.BOLD);
            v.setLetterSpacing(.012f);
        }
        if (Build.VERSION.SDK_INT >= 28) v.setAccessibilityHeading(true);
        return v;
    }

    ImageView brandMark(int side) {
        ImageView view = new ImageView(this);
        view.setImageResource(R.drawable.ic_moon);
        view.setScaleX(1.78f);
        view.setScaleY(1.78f);
        view.setLayoutParams(square(side));
        decorative(view);
        return view;
    }

    TextView clockText(int minute, int size) {
        TextView t = text(ListeningWindow.time(minute), size, TEXT, false);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setFontFeatureSettings("tnum");
        t.setLetterSpacing(-.018f);
        return t;
    }

    TextView heading(String label) {
        TextView t = text(label, 16, TEXT, true);
        if (Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        return t;
    }

    TextView paragraph(String label) {
        TextView t = text(label, 14, SUB, false);
        t.setLineSpacing(dp(4), 1.04f);
        return t;
    }

    Drawable glyph(int res, int color, int size) {
        Drawable d = getDrawable(res).mutate();
        d.setTint(color);
        d.setBounds(0, 0, dp(size), dp(size));
        return d;
    }

    ImageView icon(int res, int color, int size) {
        ImageView v = new ImageView(this);
        v.setImageDrawable(glyph(res, color, size));
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        decorative(v);
        v.setLayoutParams(square(size));
        return v;
    }

    ImageButton iconButton(int res, String label, int color, View.OnClickListener click) {
        ImageButton b = new ImageButton(this);
        b.setBackground(ripple(CLEAR, 24));
        b.setImageDrawable(glyph(res, color, 23));
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setPadding(dp(12), dp(12), dp(12), dp(12));
        b.setContentDescription(label);
        b.setTooltipText(label);
        b.setLayoutParams(square(48));
        b.setOnClickListener(click);
        return b;
    }

    void roundButton(ImageButton button, int fill, int size) {
        int inset = dp((48 - size) / 2f);
        int l = button.getPaddingLeft(), t = button.getPaddingTop();
        int r = button.getPaddingRight(), b = button.getPaddingBottom();
        button.setBackground(new InsetDrawable(ripple(fill, 24), inset));
        button.setPadding(l, t, r, b);
    }

    ImageButton skyAction(int res, String label, View.OnClickListener click) {
        ImageButton b = iconButton(res, label, TEXT, click);
        roundButton(b, 0x87111A35, 37);
        b.setPadding(dp(13), dp(13), dp(13), dp(13));
        return b;
    }

    private RippleDrawable moonlight() {
        GradientDrawable color = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFFFFE7BF, GOLD, 0xFFF3C68E});
        color.setCornerRadius(dp(18));
        return new RippleDrawable(ColorStateList.valueOf(0x30132047), color,
                rounded(Color.WHITE, 18));
    }

    Button button(String label, int icon, boolean primary, View.OnClickListener click) {
        Button b = baseButton();
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, primary ? 17 : 15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setMinHeight(dp(primary ? 56 : 50));
        b.setMinimumHeight(dp(primary ? 56 : 50));
        b.setPadding(dp(12), dp(11), dp(12), dp(11));
        b.setOnClickListener(click);
        b.setBackground(primary ? moonlight() : ripple(NEST, 16));
        label(b, label, icon, primary ? INK : ACCENT);
        return b;
    }

    Button link(String title, int icon, View.OnClickListener click) {
        Button b = baseButton();
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        b.setPadding(dp(8), dp(5), dp(8), dp(5));
        b.setBackground(ripple(CLEAR, 16));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setOnClickListener(click);
        label(b, title, icon, ACCENT);
        return b;
    }

    private Button baseButton() {
        Button result = new Button(this);
        result.setStateListAnimator(null);
        result.setMinWidth(0);
        result.setMinimumWidth(0);
        result.setGravity(Gravity.CENTER);
        result.setLetterSpacing(0);
        result.setAllCaps(false);
        result.setIncludeFontPadding(false);
        return result;
    }

    void label(Button b, String title, int image, int color) {
        b.setTextColor(color);
        b.setContentDescription(title);
        if (image == 0) {
            b.setText(title);
            return;
        }
        SpannableString span = new SpannableString("\uFFFC  " + title);
        int size = b.getTextSize() >= dp(16) ? 21 : 18;
        ImageSpan pic = new ImageSpan(glyph(image, color, size)) {
            @Override public void draw(Canvas c, CharSequence s, int start, int end, float x,
                                       int top, int baseline, int bottom, Paint paint) {
                Drawable d = getDrawable();
                float y = baseline + (paint.ascent() + paint.descent() - d.getBounds().height()) / 2f;
                c.save();
                c.translate(x, y);
                d.draw(c);
                c.restore();
            }
        };
        span.setSpan(pic, 0, 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.setText(span);
    }

    void leading(TextView t, int image, int tint, int size, int pad) {
        t.setCompoundDrawables(glyph(image, tint, size), null, null, null);
        t.setCompoundDrawablePadding(dp(pad));
    }

    void asButton(View v, String name, View.OnClickListener click) {
        v.setFocusable(true);
        v.setClickable(true);
        v.setContentDescription(name);
        v.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Button.class.getName());
            }
        });
        v.setOnClickListener(click);
    }

    LinearLayout row(int image, String label, String value, View.OnClickListener click) {
        LinearLayout row = horizontal();
        row.setMinimumHeight(dp(58));
        row.setPadding(dp(17), dp(11), dp(13), dp(11));
        row.setBackground(ripple(CLEAR, 12));
        int tint = image == R.drawable.ic_music ? LILAC : image == R.drawable.ic_time
                ? GOLD : image == R.drawable.ic_tuning || image == R.drawable.ic_shield ? MINT : ACCENT;
        row.addView(icon(image, tint, 22));
        space(row, 13);
        TextView name = text(label, 16, TEXT, false);
        TextView end = text(value, 14, SUB, false);
        decorative(name);
        decorative(end);
        if (value.isEmpty()) {
            // Reserve space for the chevron before measuring long, large-print labels.
            row.addView(name, weight());
        } else if (largeFont() || name.getPaint().measureText(label)
                + end.getPaint().measureText(value) > dp(Math.min(widthDp(), 560) - 2 * gutter - 114)) {
            LinearLayout stack = vertical();
            stack.addView(name);
            space(stack, 4);
            end.setMaxLines(2);
            end.setEllipsize(TextUtils.TruncateAt.END);
            stack.addView(end);
            row.addView(stack, weight());
        } else {
            row.addView(name);
            end.setGravity(Gravity.END);
            end.setSingleLine();
            end.setEllipsize(TextUtils.TruncateAt.END);
            end.setPadding(dp(6), 0, 0, 0);
            row.addView(end, weight());
        }
        if (click != null) {
            space(row, 5);
            row.addView(icon(R.drawable.ic_right, MUTED, 17));
            asButton(row, value.isEmpty() ? label : getString(R.string.label_value, label, value), click);
        } else {
            row.setContentDescription(getString(R.string.label_value, label, value));
        }
        return row;
    }

    Switch toggle(int image, String name, boolean on) {
        Switch toggle = new Switch(this);
        toggle.setText(name);
        toggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        toggle.setTextColor(TEXT);
        toggle.setGravity(Gravity.CENTER_VERTICAL);
        toggle.setChecked(on);
        toggle.setMinHeight(dp(58));
        toggle.setPadding(dp(17), dp(10), dp(17), dp(10));
        toggle.setSwitchPadding(dp(10));
        toggle.setBackground(ripple(CLEAR, 12));
        leading(toggle, image, ACCENT, 22, 13);
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setThumbTintList(new ColorStateList(states, new int[]{ACCENT, 0xFFD3DBED}));
        toggle.setTrackTintList(new ColorStateList(states, new int[]{0xFF637FCD, 0xFF526079}));
        return toggle;
    }

    void toast(String feedback) { Toast.makeText(this, feedback, Toast.LENGTH_LONG).show(); }

    AlertDialog.Builder dialog(String title, String message) {
        return new AlertDialog.Builder(this).setTitle(title).setMessage(message);
    }

    void settings(String action) {
        Intent intent = new Intent(action);
        if (Settings.ACTION_APPLICATION_DETAILS_SETTINGS.equals(action)) {
            intent.setData(Uri.fromParts("package", getPackageName(), null));
        }
        if (Settings.ACTION_APP_NOTIFICATION_SETTINGS.equals(action)) {
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        }
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException missing) {
            toast(getString(R.string.manual_settings));
        }
    }

    int alarmVolume() {
        int max = Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM));
        return Math.round(audio.getStreamVolume(AudioManager.STREAM_ALARM) * 100f / max);
    }

    void open(Class<? extends Activity> page) {
        startActivity(new Intent(this, page));
    }
}
